@file:OptIn(UnstableApi::class)

package com.musicverse.app.ui.image

import android.content.Context
import android.graphics.SurfaceTexture
import android.net.ConnectivityManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import java.io.File
import java.util.Locale

/*
 * Penanganan Canvas / sampul bergerak ala Mochy (`CanvasArtworkPlayer.kt`):
 *  - SATU thread khusus menjalankan semua pemutar canvas, jadi membangun/melepas pemutar tidak pernah menahan thread
 *    utama di tengah scroll atau animasi sheet;
 *  - penyangga kecil (klip canvas hanya beberapa detik; bawaan media3 mengklaim ~131 MB untuk video);
 *  - TextureView hidup lebih lama daripada sesi ([CanvasTexture]), jadi URL baru (cadangan) memakai tampilan yang sama;
 *  - cache disk TERPISAH dari cache video YouTube (768 MB, di-prefetch) supaya loop kecil tidak terusir olehnya;
 *  - trek audio dimatikan: tidak ada AudioTrack kedua yang bisa mengganggu mesin audio utama.
 */

private const val CANVAS_CACHE_FOLDER = "canvas_video"
private const val CANVAS_CACHE_BYTES = 300L * 1024 * 1024

/** Cache disk loop canvas (satu [SimpleCache] per proses; dua instance pada folder yang sama menyebabkan crash). */
internal object CanvasVideoCache {
    @Volatile private var cache: SimpleCache? = null

    fun get(context: Context): SimpleCache =
        cache ?: synchronized(this) {
            cache ?: run {
                val app = context.applicationContext
                SimpleCache(File(app.cacheDir, CANVAS_CACHE_FOLDER), LeastRecentlyUsedCacheEvictor(CANVAS_CACHE_BYTES), StandaloneDatabaseProvider(app))
                    .also { cache = it }
            }
        }

    /** Kosongkan; canvas yang sedang membaca berkas masih memegangnya terbuka. */
    fun clear(context: Context) {
        val all = get(context)
        all.keys.toList().forEach { key -> runCatching { all.removeResource(key) } }
    }

    fun bytes(context: Context): Long =
        File(context.applicationContext.cacheDir, CANVAS_CACHE_FOLDER).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Pabrik sumber media: baca dari cache bila ada, selebihnya dari jaringan. */
    fun mediaSourceFactory(context: Context): MediaSource.Factory {
        val http =
            DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(10_000)
                .setReadTimeoutMs(15_000)
        val upstream = DefaultDataSource.Factory(context.applicationContext, http)
        val cached =
            CacheDataSource.Factory()
                .setCache(get(context))
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return DefaultMediaSourceFactory(cached)
    }
}

/** Penghemat data menyala (dan jaringannya berbayar): canvas tetap di versi ringan walau kualitas terbaik dipilih. */
internal fun isDataSaverActive(context: Context): Boolean =
    runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        cm.isActiveNetworkMetered && cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
    }.getOrDefault(false)

/** Tautan canvas berupa playlist HLS atau MP4 polos; null = biarkan media3 menebak dari isi. */
internal fun canvasMimeType(url: String): String? {
    val lower = url.lowercase(Locale.ROOT)
    val path = lower.substringBefore('?')
    return when {
        path.endsWith(".m3u8") || ".m3u8" in lower -> MimeTypes.APPLICATION_M3U8
        path.endsWith(".mp4") || ".mp4" in lower -> MimeTypes.VIDEO_MP4
        path.endsWith(".webm") || ".webm" in lower -> MimeTypes.VIDEO_WEBM
        else -> null
    }
}

/** Kejadian dari pemutar, SELALU dikirim di thread utama. */
internal interface CanvasEvents {
    fun onFirstFrame()

    fun onVideoSize(
        width: Int,
        height: Int,
        pixelRatio: Float,
    )

    fun onError()
}

// Satu thread untuk semua pemutar canvas.
private object CanvasVideoThread {
    val handler: Handler by lazy { Handler(HandlerThread("MvCanvasVideo").apply { start() }.looper) }
}

/** Pemutar satu klip canvas; disentuh hanya di thread canvas, thread utama cuma mengirim perintah. */
internal class CanvasVideoSession(
    context: Context,
    private val mediaSourceFactory: MediaSource.Factory,
    playing: Boolean,
    // Versi paling tajam yang sanggup dibawa dekoder, bukan yang kecil dan cepat mulai.
    private var bestQuality: Boolean,
    private val events: CanvasEvents,
) {
    private val appContext = context.applicationContext
    private val handler = CanvasVideoThread.handler
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var player: ExoPlayer? = null

    @Volatile private var surface: Surface? = null

    @Volatile private var released = false

    @Volatile private var wantPlaying = playing

    private val listener =
        object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                main.post { if (!released) events.onError() }
            }

            override fun onRenderedFirstFrame() {
                main.post { if (!released) events.onFirstFrame() }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width <= 0 || videoSize.height <= 0) return
                main.post { if (!released) events.onVideoSize(videoSize.width, videoSize.height, videoSize.pixelWidthHeightRatio) }
            }
        }

    init {
        handler.post {
            if (released) return@post
            // Klip canvas pendek dan berulang: batasi penyangga, jangan klaim jatah 131 MB bawaan media3 untuk video.
            val loadControl =
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(2_000, 6_000, 500, 1_000)
                    .setTargetBufferBytes(4 * 1024 * 1024)
                    .build()
            player =
                ExoPlayer.Builder(appContext)
                    .setLooper(handler.looper)
                    .setLoadControl(loadControl)
                    .setMediaSourceFactory(mediaSourceFactory)
                    .build()
                    .apply {
                        applyQuality(bestQuality)
                        // Canvas bisu: tanpa trek audio sama sekali (hemat dekoder, tak ada sesi audio kedua).
                        trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
                        volume = 0f
                        repeatMode = Player.REPEAT_MODE_ONE
                        videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                        playWhenReady = wantPlaying
                        addListener(listener)
                        surface?.let(::setVideoSurface)
                    }
        }
    }

    fun setPlaying(playing: Boolean) {
        wantPlaying = playing
        handler.post { player?.let { if (it.playWhenReady != playing) it.playWhenReady = playing } }
    }

    // Perubahan mengganti gambar di tempat, tanpa muat ulang.
    fun setBestQuality(best: Boolean) =
        handler.post {
            if (best == bestQuality) return@post
            bestQuality = best
            player?.applyQuality(best)
        }

    // Apple mengirim ukuran sampai 4K, dan ExoPlayer membuang semua yang lebih besar dari layar kecuali diminta lain.
    private fun ExoPlayer.applyQuality(best: Boolean) {
        trackSelectionParameters =
            trackSelectionParameters.buildUpon().apply {
                if (best) {
                    clearVideoSizeConstraints()
                    setMaxVideoBitrate(Int.MAX_VALUE)
                    clearViewportSizeConstraints()
                    // Gambar terbesar yang bisa diputar dekoder, pada bitrate terbaik untuk ukuran itu.
                    setForceHighestSupportedBitrate(true)
                } else {
                    setMaxVideoSize(1280, 1280)
                    setMaxVideoBitrate(2_500_000)
                    setViewportSizeToPhysicalDisplaySize(true)
                    setForceHighestSupportedBitrate(false)
                }
            }.build()
    }

    fun load(url: String) =
        handler.post {
            val p = player ?: return@post
            val item =
                MediaItem.Builder()
                    .setUri(url.trim())
                    .apply { canvasMimeType(url)?.let(::setMimeType) }
                    .build()
            p.stop()
            p.setMediaItem(item)
            p.prepare()
            p.playWhenReady = wantPlaying
        }

    fun attach(texture: SurfaceTexture) =
        handler.post {
            if (released) return@post
            surface?.release()
            surface = Surface(texture).also { player?.setVideoSurface(it) }
        }

    // Menunggu di sini, di luar thread utama, sampai dekoder melepas texture, baru mengembalikannya untuk dibebaskan.
    fun detach(texture: SurfaceTexture) =
        handler.post {
            surface?.let { player?.clearVideoSurface(it) }
            surface?.release()
            surface = null
            main.post { texture.release() }
        }

    fun release() {
        released = true
        handler.post {
            player?.removeListener(listener)
            player?.release()
            player = null
            surface?.release()
            surface = null
        }
    }
}

/** Menjaga texture tampilan tetap hidup sampai thread canvas selesai memakainya, dan memberikannya ke sesi yang berlaku. */
internal class CanvasTexture : TextureView.SurfaceTextureListener {
    private var available: SurfaceTexture? = null

    var session: CanvasVideoSession? = null
        set(value) {
            field = value
            available?.let { value?.attach(it) }
        }

    override fun onSurfaceTextureAvailable(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        available = texture
        session?.attach(texture)
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        available = null
        val current = session ?: return true
        current.detach(texture)
        // false: texture dibebaskan setelah dekoder melepasnya, bukan selagi masih menggambar ke sana.
        return false
    }

    override fun onSurfaceTextureSizeChanged(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) = Unit

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}
