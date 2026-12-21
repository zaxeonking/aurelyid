package com.musicverse.app.welcome

import com.musicverse.app.splash.SplashSpec
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import com.musicverse.shared.data.storage.parseBackupFile
import com.musicverse.app.designsystem.MvSpinner
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import com.musicverse.shared.core.result.Outcome
import android.Manifest
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.animation.ExitTransition
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvStrokeIcon
import com.musicverse.app.local.openAppSettings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.musicverse.app.ui.settings.LegalScreen
import com.musicverse.shared.domain.download.local.localAudioPermissionFor
import com.musicverse.shared.legal.LegalDocs
import com.musicverse.shared.together.cleanMemberName
import kotlinx.coroutines.launch

/** Penanda "Selamat datang sudah dilewati" di `KeyValueStore`. Hapus kunci ini untuk melihat layarnya lagi. */
internal const val WELCOME_DONE_KEY = "musicverse:welcome:v1"

/**
 * Tahap pembuka: Loading (baca penanda) -> [Boot: spinner + muat data] -> [Welcome: onboarding] -> [Warm] -> Ready.
 * Pengguna baru: Welcome berhenti sesudah Quick Tour, Warm berjalan sebagai layar "Menyiapkan", lalu kembali ke
 * Welcome di layar Ready (isi aplikasi sudah dikomposisi di baliknya); tombolnya membuka Beranda (fase Ready).
 */
private enum class OpenPhase { Loading, Boot, Welcome, Warm, AccountGate, Ready }

/**
 * Spinner sesudah splash tampil paling singkat ini (+-3 dtk) dan paling lama menunggu data (offline/lambat).
 * Hitungan mulai saat spinner muncul (= splash selesai), karena kerjaan berat memang baru dimulai saat itu.
 */
private const val BOOT_MIN_MS = 3_000L
private const val BOOT_MAX_MS = 12_000L

/**
 * Pemanasan: isi aplikasi dikomposisi di balik spinner, dan spinner baru dibuka bila thread utama benar-benar tenang
 * ([WARM_CALM_MS] berturut-turut tanpa frame lebih lambat dari [WARM_SLOW_FRAME_MS]), bukan setelah timer buta.
 * Paling singkat [WARM_MIN_MS], paling lama [WARM_MAX_MS] (HP lambat tidak boleh macet di layar ini).
 */
private const val RESTORE_WAIT_MS = 30_000L
private const val WARM_MIN_MS = 400L
private const val WARM_MAX_MS = 4_000L
private const val WARM_CALM_MS = 500L
private const val WARM_SLOW_FRAME_MS = 40L

/** Isi aplikasi mulai dikomposisi di balik spinner sesudah animasi masuk spinner selesai. */
private const val EARLY_CONTENT_DELAY_MS = 700L

/** Spinner memudar 400 ms; sesudah ini aplikasi dianggap terlihat dan kerjaan latar boleh jalan. */
private const val REVEAL_SETTLE_MS = 600L

/**
 * Pembuka aplikasi.
 *
 * Pemasangan baru / habis pembaruan ([BootFlags.needsPreparation]): splash tampil BERSIH (tanpa apa-apa di baliknya,
 * lihat `MvSplashGate`), lalu spinner [BootLoaderScreen] +-3 dtk. Selama spinner: database dibuat,
 * data lama diimpor, konfigurasi dimuat (dimulai `MusicVerseApp` begitu splash selesai), dan isi aplikasi dikomposisi
 * sekali di baliknya. Pemasangan baru lanjut ke [WelcomeScreen]; sesudah Quick Tour spinner tampil lagi untuk pemanasan
 * ("Menyiapkan"), lalu layar Ready menutup onboarding.
 * Peluncuran biasa: langsung masuk.
 */
@Composable
fun WelcomeGate(
    app: MusicVerseApp,
    content: @Composable () -> Unit,
) {
    var phase by remember { mutableStateOf(OpenPhase.Loading) }
    // null = belum terbaca. Dibaca di tahap Boot (database baru boleh disentuh sesudah splash).
    var welcomeSeen by remember { mutableStateOf<Boolean?>(null) }
    // Sekali menyala, tetap menyala: isi aplikasi tidak boleh dibuang lalu dikomposisi ulang.
    var earlyContent by remember { mutableStateOf(false) }
    // Onboarding sedang menjalankan "Menyiapkan" (Warm) di tengah jalan: sesudahnya kembali ke onboarding, bukan ke Beranda.
    var resumeOnboarding by remember { mutableStateOf(false) }
    // Sekali menyala, tetap menyala: isi aplikasi sudah dikomposisi dan tenang di balik layar penutup onboarding.
    var warmedBehind by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val fontsDone by app.startup.fonts.collectAsState()
    val launchDone by app.startup.launch.collectAsState()
    val configDone by app.startup.config.collectAsState()
    val restoreState by app.onboardingRestore.state.collectAsState()
    val versionNow = remember(app) { BootFlags.installedVersionCode(app) }

    LaunchedEffect(app) {
        if (phase == OpenPhase.Loading) {
            phase =
                when {
                    // Pemasangan baru / habis pembaruan: spinner persiapan dulu (Selamat Datang, bila perlu, sesudahnya).
                    BootFlags.needsPreparation(app) -> OpenPhase.Boot
                    // Jaga-jaga: versi sudah disiapkan tapi Selamat Datang belum dilewati.
                    app.keyValueStore.get(WELCOME_DONE_KEY) == null -> OpenPhase.Welcome
                    // Pengguna lama yang belum login dan belum punya profil Guest: pilih dulu salah satunya.
                    needsAccountGate(app) -> OpenPhase.AccountGate
                    else -> OpenPhase.Ready
                }
        }
    }
    // Satu cabang per fase. PENTING: efek ini berkunci `phase`, jadi begitu `phase` diubah dari DALAM efek, coroutine
    // lamanya dibatalkan. Karena itu tiap fase berjalan di coroutine barunya sendiri, bukan lanjutan fase sebelumnya.
    LaunchedEffect(phase) {
        when (phase) {
            OpenPhase.Boot -> {
                coroutineScope {
                    val minimum = async { delay(BOOT_MIN_MS) }
                    launch {
                        // Spinner sudah tersusun saat splash mulai keluar; database jangan disentuh sebelum splash hilang.
                        withTimeoutOrNull(BOOT_MAX_MS) { app.startup.splashDone.first { it } }
                        welcomeSeen = app.keyValueStore.get(WELCOME_DONE_KEY) != null
                    }
                    withTimeoutOrNull(BOOT_MAX_MS) {
                        combine(app.startup.fonts, app.startup.config, app.startup.launch) { f, c, l -> f && c && l }.first { it }
                    }
                    minimum.await()
                }
                phase = if (welcomeSeen == false) OpenPhase.Welcome else OpenPhase.Warm
            }
            OpenPhase.Warm -> {
                // Cadangan pilihan onboarding dimuat di sini. Jaringan lambat: lanjut, pemuatan tetap berjalan.
                withTimeoutOrNull(RESTORE_WAIT_MS) { app.onboardingRestore.runPending() }
                val startedAt = SystemClock.uptimeMillis()
                awaitFramesCalm(calmMs = WARM_CALM_MS, maxMs = WARM_MAX_MS, slowFrameMs = WARM_SLOW_FRAME_MS)
                val left = WARM_MIN_MS - (SystemClock.uptimeMillis() - startedAt)
                if (left > 0) delay(left)
                // Tandai SESUDAH selesai: bila proses dimatikan di tengah jalan, persiapan diulang pada pembukaan berikutnya.
                BootFlags.markPrepared(app, versionNow)
                if (resumeOnboarding) {
                    resumeOnboarding = false
                    warmedBehind = true
                    phase = OpenPhase.Welcome
                } else {
                    // Pengguna lama habis pembaruan: sama, belum login / belum Guest = gate dulu.
                    phase = if (needsAccountGate(app)) OpenPhase.AccountGate else OpenPhase.Ready
                }
            }
            OpenPhase.Ready -> {
                // Spinner (bila ada) selesai memudar: baru kerjaan latar yang ditunda di MusicVerseApp boleh mulai.
                delay(REVEAL_SETTLE_MS)
                app.startup.revealSettled()
            }
            else -> Unit
        }
    }
    // Komposisi pertama isi aplikasi (paling mahal: kode belum dikompilasi/JIT, font + gambar pertama) dimulai di balik
    // spinner selagi data masih dimuat, bukan sesudahnya. Menunggu font + konfigurasi supaya tidak dikomposisi dua kali,
    // dan menunggu animasi masuk spinner selesai. Pemasangan baru (Selamat Datang belum dilewati) menunggu tahap Warm
    // supaya layar Selamat Datang tidak ikut berat.
    LaunchedEffect(phase, fontsDone, configDone, welcomeSeen) {
        if (phase == OpenPhase.Boot && fontsDone && configDone && welcomeSeen == true && !earlyContent) {
            delay(EARLY_CONTENT_DELAY_MS)
            earlyContent = true
        }
    }

    val step =
        when {
            phase == OpenPhase.Ready -> BootStep.Done
            !fontsDone -> BootStep.Fonts
            !configDone -> BootStep.Config
            !launchDone || restoreState == RestoreState.Running -> BootStep.Data
            else -> BootStep.Warm
        }

    Box(Modifier.fillMaxSize().background(MvTheme.colors.bg)) {
        if (earlyContent || warmedBehind || phase == OpenPhase.Warm || phase == OpenPhase.AccountGate || phase == OpenPhase.Ready) content()
        // Layar penutup memudar keluar di atas Beranda yang sudah siap, bukan terpotong.
        AnimatedVisibility(
            visible = phase == OpenPhase.Welcome,
            enter = EnterTransition.None,
            exit = fadeOut(tween(if (MvTheme.motion.reduce) 120 else 320)),
        ) {
            WelcomeScreen(
                app = app,
                warmed = warmedBehind,
                // Sesudah Quick Tour: spinner "Menyiapkan" (Warm), lalu kembali ke onboarding di layar Ready.
                onPrepare = {
                    resumeOnboarding = true
                    phase = OpenPhase.Warm
                },
                onFinish = {
                    scope.launch {
                        // Penanda selesai ditulis di sini (tombol di layar Ready), bukan lebih awal.
                        app.keyValueStore.set(WELCOME_DONE_KEY, "1")
                        // Belum dipanaskan = pilihan tertunda masih harus dimuat di Warm.
                        if (warmedBehind) app.onboardingRestore.clear()
                        app.startup.onboardingSettled()
                        resumeOnboarding = false
                        // Sudah dipanaskan: langsung masuk. Dibuka ulang langsung di layar Ready (mis. proses
                        // dimatikan): belum dipanaskan, jadi lewat spinner dulu.
                        phase = if (warmedBehind) OpenPhase.Ready else OpenPhase.Warm
                    }
                },
            )
        }
        // Pengguna lama tanpa login/Guest: buat profil Guest atau masuk Google. Hilang selamanya begitu salah satunya ada.
        AnimatedVisibility(
            visible = phase == OpenPhase.AccountGate,
            enter = EnterTransition.None,
            exit = fadeOut(tween(if (MvTheme.motion.reduce) 120 else 320)),
        ) {
            AccountGateScreen(app = app, onDone = { phase = OpenPhase.Ready })
        }
        // Spinner tetap dikomposisi sampai animasi keluarnya selesai. Tanpa animasi masuk saat kembali dari Selamat
        // Datang ke Warm (langsung menutup supaya komposisi aplikasi tidak terlihat setengah jadi).
        AnimatedVisibility(
            visible = phase == OpenPhase.Boot || phase == OpenPhase.Warm,
            enter = fadeIn(tween(0)),
            exit = fadeOut(tween(if (MvTheme.motion.reduce) 0 else 400)),
        ) {
            BootLoaderScreen(step = step)
        }
    }
}

/**
 * Menunggu sampai thread utama tenang: [calmMs] berturut-turut tanpa jarak antar-frame lebih dari [slowFrameMs]
 * (frame lambat mengulang hitungan). Mengukur frame yang nyata, jadi komposisi pertama yang masih berjalan (JIT,
 * font, gambar) membuat penantian diperpanjang, sampai paling lama [maxMs].
 */
private suspend fun awaitFramesCalm(
    calmMs: Long,
    maxMs: Long,
    slowFrameMs: Long,
) {
    val deadline = SystemClock.uptimeMillis() + maxMs
    var last = withFrameNanos { it }
    var calmSince = last
    while (SystemClock.uptimeMillis() < deadline) {
        val now = withFrameNanos { it }
        if ((now - last) / 1_000_000L > slowFrameMs) calmSince = now
        last = now
        if ((now - calmSince) / 1_000_000L >= calmMs) return
    }
}

/** Langkah onboarding, sesuai urutan. [Profile] = "Make It Yours", [Tour] = Quick Tour, [Ready] = penutup. "Preparing" bukan langkah: itu fase Warm di [WelcomeGate]. [Music] hanya untuk pengguna baru, [Permission] hanya bila ada izin kurang. */
private enum class WelcomePage { Hello, Policy, Choose, WelcomeBack, Restore, Music, Permission, Profile, CardReveal, Tour, Ready }

/** Easing elemen keluar (blueprint F): (0.4, 0, 1, 1). */
/** Isi yang lebih tinggi dari layar dikecilkan sampai muat (pengganti gulir). */
private fun Modifier.fitHeight(centered: Boolean): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
        val height = constraints.maxHeight
        val scale = if (placeable.height > height) height.toFloat() / placeable.height else 1f
        layout(placeable.width, height) {
            val y = if (centered && scale == 1f) (height - placeable.height) / 2 else 0
            placeable.placeWithLayer(0, y) {
                scaleX = scale
                scaleY = scale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            }
        }
    }

/** Lebar isi paling besar di tablet (blueprint E). */
private val CONTENT_MAX_WIDTH = 480.dp

/** Langkah terakhir dan jalur, supaya onboarding dilanjutkan bila aplikasi ditutup di tengah jalan. */
private const val ONBOARDING_STEP_KEY = "musicverse:onboarding:v2"

/** Isi: "versi|waktu setuju (ms)". Naikkan [TERMS_VERSION] bila ketentuan berubah. */
private const val TERMS_KEY = "musicverse:terms-accepted"
private const val TERMS_VERSION = "1"

private val BellIcon =
    mvStrokeIcon("Bell", "M18 8 A6 6 0 0 0 6 8 C6 15 3 17 3 17 L21 17 C21 17 18 15 18 8 Z M13.7 21 A2 2 0 0 1 10.3 21")
internal val DownloadIcon = mvStrokeIcon("Download", "M12 3 V15 M7 10 L12 15 L17 10 M5 21 H19")
internal val LyricsIcon = mvStrokeIcon("Lyrics", "M4 6 H20 M4 12 H20 M4 18 H13")
private val SlidersIcon = mvStrokeIcon("Sliders", "M6 4 V20 M12 4 V20 M18 4 V20 M4 9 H8 M10 15 H14 M16 7 H20")

@Composable
private fun WelcomeScreen(
    app: MusicVerseApp,
    warmed: Boolean,
    onPrepare: () -> Unit,
    onFinish: () -> Unit,
) {
    OnbTheme {
        // null = posisi tersimpan belum terbaca.
        var saved by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) { saved = app.keyValueStore.get(ONBOARDING_STEP_KEY).orEmpty() }
        val start = saved
        if (start == null) {
            Box(Modifier.fillMaxSize().background(MvTheme.colors.bg))
        } else {
            OnboardingSteps(app, start, warmed, onPrepare, onFinish)
        }
    }
}

@Composable
private fun OnboardingSteps(
    app: MusicVerseApp,
    saved: String,
    warmed: Boolean,
    onPrepare: () -> Unit,
    onFinish: () -> Unit,
) {
    val c = MvTheme.colors
    val context = LocalContext.current

    // Izin notifikasi hanya ada di Android 13+; izin yang sudah diberikan (mis. pasang ulang dengan data) tidak ditawarkan.
    val needsNotification =
        remember {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        }
    // Izin audio (folder "Lokal"): READ_MEDIA_AUDIO di Android 13+, READ_EXTERNAL_STORAGE di bawahnya.
    val audioPermissionName = remember { localAudioPermissionFor(Build.VERSION.SDK_INT) }
    val needsAudio =
        remember { context.checkSelfPermission(audioPermissionName) != PackageManager.PERMISSION_GRANTED }
    val needsPermissionPage = needsNotification || needsAudio
    var step by rememberSaveable {
        mutableStateOf(WelcomePage.entries.firstOrNull { it.name == saved.substringBefore('|') } ?: WelcomePage.Hello)
    }
    var newUser by rememberSaveable { mutableStateOf(saved.substringAfter('|', "new") == "new") }
    // Layar cek/pulihkan tidak masuk riwayat: hanya ada selagi sedang dilalui.
    val inBackupSteps = step == WelcomePage.WelcomeBack || step == WelcomePage.Restore
    // Guest yang kembali dari cadangan sudah punya nama: halaman nama & foto dilewati (bisa diatur nanti).
    val signedIn = app.accountAuthModel.ui.collectAsState().value.session != null
    val restoredGuestName by app.guestProfileStore.name.collectAsState()
    val skipProfile = !newUser && !signedIn && restoredGuestName != null
    val pages =
        remember(needsPermissionPage, newUser, inBackupSteps, skipProfile) {
            WelcomePage.entries.filter {
                (it != WelcomePage.Permission || needsPermissionPage) &&
                    (it != WelcomePage.Music || newUser) &&
                    ((it != WelcomePage.Profile && it != WelcomePage.CardReveal) || !skipProfile) &&
                    ((it != WelcomePage.WelcomeBack && it != WelcomePage.Restore) || inBackupSteps)
            }
        }
    // Langkah tersimpan bisa sudah tidak berlaku (mis. izin sudah diberikan): pakai langkah berlaku terakhir sebelumnya.
    val index = pages.indexOfLast { it.ordinal <= step.ordinal }.coerceAtLeast(0)
    val page = pages[index]
    LaunchedEffect(step, newUser) {
        app.keyValueStore.set(ONBOARDING_STEP_KEY, "${step.name}|${if (newUser) "new" else "account"}")
    }
    // Aplikasi dibuka lagi di layar profil atau sesudahnya padahal izin sudah dicabut: izin tetap wajib.
    LaunchedEffect(Unit) { if (step.ordinal >= WelcomePage.Profile.ordinal && needsPermissionPage) step = WelcomePage.Permission }
    var guestName by rememberSaveable { mutableStateOf("") }
    var accepted by rememberSaveable { mutableStateOf(false) }
    // Dibuka lagi di langkah cadangan tetapi sesi sudah tidak ada: kembali ke pilihan.
    // Dibaca langsung dari model: state Compose bisa tertinggal satu frame sesudah login berhasil.
    LaunchedEffect(inBackupSteps) {
        if (inBackupSteps && app.accountAuthModel.ui.value.session == null) step = WelcomePage.Choose
    }
    fun afterBackup() {
        val guestRestored =
            !newUser && app.accountAuthModel.ui.value.session == null && app.guestProfileStore.name.value != null
        step =
            when {
                needsPermissionPage -> WelcomePage.Permission
                guestRestored -> WelcomePage.Tour
                else -> WelcomePage.Profile
            }
    }
    fun answerRestore() {
        app.accountAuthModel.ui.value.session?.userId?.let { app.loginSyncFlow.markRestoreAnswered(it) }
    }
    val scope = rememberCoroutineScope()
    // Dari tombol: maju dari [from]; ketukan ganda saat transisi tidak melompati langkah.
    var preparing by remember { mutableStateOf(false) }
    fun next(from: WelcomePage) {
        if (from != page) return
        if (from == WelcomePage.Tour) {
            // Sesudah tur: "Menyiapkan" (fase Warm di WelcomeGate). Sudah dipanaskan (mundur lalu maju lagi): langsung Ready.
            if (!preparing) {
                preparing = true
                scope.launch {
                    if (warmed && !app.onboardingRestore.hasPending()) {
                        step = WelcomePage.Ready
                        preparing = false
                        return@launch
                    }
                    // Langkah tujuan disimpan dulu: bila proses mati selagi menyiapkan, onboarding lanjut di Ready.
                    app.keyValueStore.set(ONBOARDING_STEP_KEY, "${WelcomePage.Ready.name}|${if (newUser) "new" else "account"}")
                    onPrepare()
                }
            }
            return
        }
        val following = pages.getOrNull(index + 1)
        if (following == null) onFinish() else step = following
    }
    // Izin WAJIB: status dibaca langsung dari sistem (bukan dari hasil dialog saja), dan dibaca ulang saat kembali dari
    // pengaturan sistem, jadi izin yang dinyalakan lewat sana langsung terhitung.
    var notifGranted by remember { mutableStateOf(!needsNotification) }
    var audioGranted by remember { mutableStateOf(!needsAudio) }
    var notifAsked by rememberSaveable { mutableStateOf(false) }
    var audioAsked by rememberSaveable { mutableStateOf(false) }
    fun refreshPermissions() {
        if (needsNotification) {
            notifGranted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        }
        if (needsAudio) {
            audioGranted = context.checkSelfPermission(audioPermissionName) == PackageManager.PERMISSION_GRANTED
        }
    }
    DisposableEffect(context) {
        val lifecycle = (context as? LifecycleOwner)?.lifecycle
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refreshPermissions() }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    var legal by rememberSaveable { mutableStateOf<String?>(null) }

    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            notifAsked = true
            refreshPermissions()
        }
    val audioLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            audioAsked = true
            refreshPermissions()
        }
    val allGranted = notifGranted && audioGranted

    // Dibaca di komposisi: `transitionSpec` bukan lingkup @Composable.
    val reduceMotion = MvTheme.motion.reduce
    val standardEasing = MvTheme.motion.standard

    BackHandler(enabled = legal != null) { legal = null }
    BackHandler(enabled = legal == null && index > 0) { step = pages[index - 1] }
    // Kembali dimatikan selama pemulihan (didaftarkan belakangan, jadi menang atas handler di atas).
    BackHandler(enabled = page == WelcomePage.Restore) {}

    val doc = when (legal) {
        "privacy" -> LegalDocs.Privacy
        "terms" -> LegalDocs.Terms
        else -> null
    }
    if (doc != null) {
        Box(Modifier.fillMaxSize().background(c.bg).pointerInput(Unit) {}) {
            LegalScreen(doc = doc, contentPadding = WindowInsets.systemBars.asPaddingValues(), onUp = { legal = null })
        }
        return
    }

    fun leaveHello() = next(WelcomePage.Hello)

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(c.bg)
                // Isi aplikasi bisa sudah dikomposisi di baliknya (sesudah Menyiapkan): ketukan tidak boleh tembus.
                .pointerInput(Unit) {}
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
    ) {
        AnimatedContent(
            targetState = page,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                if (reduceMotion) {
                    fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                } else {
                    // Sama dengan geser sampul: selebar layar penuh, pegas teredam kritis, tanpa pudar.
                    slideInHorizontally(spring(dampingRatio = 1f, stiffness = 324f)) { it * dir } togetherWith
                        slideOutHorizontally(spring(dampingRatio = 1f, stiffness = 324f)) { -it * dir }
                }
            },
            label = "welcomePage",
        ) { p ->
            // Ukuran area halaman (di luar bilah bawah) dipakai HelloPage supaya hero mengecil di ponsel kecil.
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val viewportWidth = minOf(maxWidth, CONTENT_MAX_WIDTH)
                val viewportHeight = maxHeight
                val tapToStart =
                    if (p == WelcomePage.Hello) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = stringResource(R.string.welcome_next),
                            role = Role.Button,
                        ) { leaveHello() }
                    } else {
                        Modifier
                    }
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = CONTENT_MAX_WIDTH)
                            .fillMaxSize()
                            .then(tapToStart)
                            .then(if (p == WelcomePage.Hello) Modifier else Modifier.touchRipple(c.accent))
                            .fitHeight(centered = p != WelcomePage.Hello)
                            .padding(horizontal = 24.dp)
                            .padding(top = if (p == WelcomePage.Hello) 16.dp else 52.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = if (p == WelcomePage.Hello) Arrangement.Top else Arrangement.Center,
                ) {
                    when (p) {
                        WelcomePage.Hello -> HelloPage(viewportWidth, viewportHeight)
                        WelcomePage.Policy ->
                            PolicyPage(accepted = accepted, onAccepted = { accepted = it }, onOpen = { legal = it })
                        WelcomePage.Choose ->
                            ChoosePage(
                                app = app,
                                onNew = {
                                    newUser = true
                                    scope.launch { app.onboardingRestore.clear() }
                                    step = WelcomePage.Music
                                },
                                onSignedIn = {
                                    newUser = false
                                    answerRestore()
                                    scope.launch {
                                        app.onboardingRestore.queueCloud()
                                        afterBackup()
                                    }
                                },
                                onFileRestored = {
                                    newUser = false
                                    afterBackup()
                                },
                            )
                        WelcomePage.WelcomeBack ->
                            WelcomeBackPage(
                                app = app,
                                onNone = { if (step == WelcomePage.WelcomeBack) afterBackup() },
                                onRestore = {
                                    answerRestore()
                                    step = WelcomePage.Restore
                                },
                                onLater = {
                                    answerRestore()
                                    afterBackup()
                                },
                            )
                        WelcomePage.Restore -> RestorePage(app = app, onDone = { afterBackup() }, onSkip = { afterBackup() })
                        WelcomePage.Music -> MusicPage()
                        WelcomePage.Profile -> ProfilePage(app, name = guestName, onName = { guestName = it })
                        WelcomePage.CardReveal -> CardRevealPage(guestName, viewportHeight, onDone = { next(WelcomePage.CardReveal) })
                        WelcomePage.Tour -> TourPage(onDone = { next(WelcomePage.Tour) })
                        WelcomePage.Ready -> ReadyPage(app)
                        WelcomePage.Permission ->
                            PermissionPage(
                                notification =
                                    if (needsNotification) {
                                        PermRow(
                                            BellIcon,
                                            R.string.welcome_perm_notif_t,
                                            R.string.welcome_perm_notif_d,
                                            permAnswer(notifGranted, notifAsked),
                                        ) {
                                            // Sudah pernah ditolak: dialog sistem bisa tak muncul lagi, jadi buka pengaturan.
                                            if (notifAsked) openAppSettings(context) else notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    } else {
                                        null
                                    },
                                audio =
                                    if (needsAudio) {
                                        PermRow(
                                            HeadphonesIcon,
                                            R.string.welcome_perm_audio_t,
                                            R.string.welcome_perm_audio_d,
                                            permAnswer(audioGranted, audioAsked),
                                        ) {
                                            if (audioAsked) openAppSettings(context) else audioLauncher.launch(audioPermissionName)
                                        }
                                    } else {
                                        null
                                    },
                            )
                    }
                }
            }
        }

        Column(
            modifier = Modifier.widthIn(max = CONTENT_MAX_WIDTH).fillMaxWidth().padding(horizontal = 24.dp).align(Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Izin WAJIB dan ketentuan wajib dicentang: tombol bawah mati sampai terpenuhi.
            val needsName = page == WelcomePage.Profile && !signedIn && cleanMemberName(guestName) == null
            val restoreRunning = page == WelcomePage.Ready && app.onboardingRestore.state.collectAsState().value == RestoreState.Running
            val blocked =
                (page == WelcomePage.Permission && !allGranted) || (page == WelcomePage.Policy && !accepted) || needsName || restoreRunning
            // Features, Tour, WelcomeBack, dan Restore punya tombol sendiri; Choose maju lewat pilihannya.
            val ownButtons =
                page == WelcomePage.Hello || page == WelcomePage.CardReveal || page == WelcomePage.Tour || page == WelcomePage.Choose ||
                    page == WelcomePage.WelcomeBack || page == WelcomePage.Restore
            if (!ownButtons) {
                MvButton(
                    text =
                        stringResource(
                            when {
                                page == WelcomePage.Permission && blocked -> R.string.welcome_perm_required
                                page == WelcomePage.Policy -> R.string.ob_agree
                                index >= pages.lastIndex -> R.string.welcome_cta_listen
                                else -> R.string.welcome_next
                            },
                        ),
                    onClick = {
                        if (!blocked) {
                            if (page == WelcomePage.Policy) {
                                scope.launch {
                                    app.keyValueStore.set(TERMS_KEY, "$TERMS_VERSION|${System.currentTimeMillis()}")
                                }
                            }
                            if (page == WelcomePage.Profile && !signedIn) {
                                // Simpan dulu, baru maju: onboarding tidak boleh selesai tanpa nama tersimpan.
                                scope.launch {
                                    app.guestProfileStore.save(guestName)
                                    next(WelcomePage.Profile)
                                }
                            } else {
                                next(page)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    variant = if (blocked) MvButtonVariant.Secondary else MvButtonVariant.Primary,
                    enabled = !blocked,
                    loading = restoreRunning,
                    large = true,
                )
            }
            if (page == WelcomePage.Music) {
                MvButton(
                    text = stringResource(R.string.ob_skip),
                    onClick = { next(WelcomePage.Music) },
                    modifier = Modifier.fillMaxWidth(),
                    variant = MvButtonVariant.Secondary,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    }
}

/** Layar 4: pengguna baru, atau masuk dengan akun yang sudah ada (login memakai [MusicVerseApp.accountAuthModel]). */
@Composable
private fun ChoosePage(
    app: MusicVerseApp,
    onNew: () -> Unit,
    onSignedIn: () -> Unit,
    onFileRestored: () -> Unit,
) {
    val context = LocalContext.current
    val model = app.accountAuthModel
    val ui by model.ui.collectAsState()
    // Sesi lama yang masih ada dipulihkan dulu, supaya tidak diminta login dua kali.
    LaunchedEffect(Unit) { if (model.ui.value.session == null) model.restore() }
    // Pengguna lama punya dua jalan: berkas cadangan (tanpa akun) atau Google.
    var returning by rememberSaveable { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    var fileFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val fileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && !restoring) {
                restoring = true
                fileFailed = false
                scope.launch {
                    val ok =
                        try {
                            val text =
                                withContext(Dispatchers.IO) {
                                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                                }
                            // Hanya diperiksa; dimuat nanti di layar "Menyiapkan".
                            if (text != null && withContext(Dispatchers.Default) { parseBackupFile(text) } is Outcome.Ok) {
                                app.onboardingRestore.queueFile(text)
                                // Profil Guest dipasang sekarang supaya halaman nama & foto bisa dilewati.
                                com.musicverse.app.ui.image.restoreGuestProfile(text, app.guestProfileStore, app.profileAvatarStore)
                                true
                            } else {
                                false
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            false
                        }
                    restoring = false
                    if (ok) onFileRestored() else fileFailed = true
                }
            }
        }
    BackHandler(enabled = returning) { if (!restoring) returning = false }
    Badge(if (returning) CloudIcon else HeadphonesIcon)
    Title(stringResource(if (returning) R.string.ob_returning_title else R.string.ob_choose_title))
    Body(stringResource(if (returning) R.string.ob_returning_body else R.string.ob_choose_body))
    Spacer(Modifier.height(24.dp))
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OnbOption(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            icon = if (returning) UserIcon else SparkIcon,
            title = stringResource(if (returning) R.string.ob_returning_google else R.string.ob_choose_new),
            enabled = !ui.busy && !restoring,
        ) {
            if (!returning) {
                onNew()
            } else if (ui.session != null) {
                onSignedIn()
            } else {
                model.signIn(context, context.getString(R.string.default_web_client_id), onSignedIn)
            }
        }
        OnbOption(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            icon = if (returning) DownloadIcon else CloudIcon,
            title = stringResource(if (returning) R.string.ob_returning_file else R.string.ob_choose_account),
            enabled = !ui.busy && !restoring,
        ) {
            if (returning) fileLauncher.launch(arrayOf("*/*")) else returning = true
        }
    }
    if (ui.busy || restoring) com.musicverse.app.designsystem.MvLoadingDotsBlock(height = 56.dp)
    if (fileFailed) Body(stringResource(R.string.ob_returning_file_failed))
    val error = ui.message
    if (returning && error != null && !ui.messageOk) Body(error)
}

/** Layar 5: dari mana musik datang. Sengaja tanpa pilihan provider. */
@Composable
private fun MusicPage() {
    Badge(DiscIcon)
    Title(stringResource(R.string.ob_music_title))
    Body(stringResource(R.string.ob_music_body))
}

@Composable
private fun Dots(
    count: Int,
    selected: Int,
) {
    val c = MvTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(if (i == selected) 20.dp else 8.dp, 8.dp)
                    .clip(CircleShape)
                    .background(if (i == selected) c.accent else c.inkFaint.copy(alpha = 0.5f)),
            )
        }
    }
}

@Composable
internal fun Badge(icon: ImageVector) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val pop = remember { Animatable(if (reduce) 1f else 0f) }
    val spin = remember { Animatable(0f) }
    val ring = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 220f)) }
    // Cincin memancar tiga kali saat halaman masuk, lalu diam.
    LaunchedEffect(Unit) {
        if (!reduce) {
            repeat(3) {
                ring.snapTo(0f)
                ring.animateTo(1f, tween(1100))
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(128.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(128.dp)) {
            val p = ring.value
            if (p < 1f) drawCircle(c.accent.copy(alpha = 0.5f * (1f - p)), 40.dp.toPx() + 24.dp.toPx() * p, style = Stroke(2.dp.toPx()))
        }
        Box(
            modifier =
                Modifier
                    .size(80.dp)
                    .graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                        rotationZ = spin.value
                    }.pressBounce()
                    .clip(CircleShape)
                    .background(c.ink)
                    .pointerInput(reduce) {
                        detectTapGestures {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (!reduce && !spin.isRunning) {
                                scope.launch {
                                    spin.animateTo(360f, spring(dampingRatio = 0.6f, stiffness = 120f))
                                    spin.snapTo(0f)
                                }
                            }
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(icon, contentDescription = null, tint = c.bg, size = 38.dp)
        }
    }
}

@Composable
internal fun Title(text: String) {
    BasicText(
        text,
        style =
            MvTheme.type.pageTitle.copy(
                color = MvTheme.colors.ink,
                fontSize = 34.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.04).em,
                textAlign = TextAlign.Center,
            ),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    )
}

@Composable
internal fun Body(text: String) {
    BasicText(
        text,
        style = MvTheme.type.bodyLarge.copy(color = MvTheme.colors.inkMuted, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    )
}

/** Huruf A + tiga batang (sama seperti splash): batang tumbuh bergantian, lalu bergoyang pelan seperti equalizer. */
@Composable
internal fun AnimatedLogo(size: Dp) {
    val accent = MvTheme.colors.accent
    val reduce = MvTheme.motion.reduce
    val entrance = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(reduce) { if (!reduce) entrance.animateTo(1f, tween(1100, easing = LinearEasing)) }
    val idle = rememberInfiniteTransition(label = "logoIdle")
    val phase by idle.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "logoPhase",
    )
    Box(Modifier.size(size)) {
        Canvas(Modifier.matchParentSize()) {
            val side = this.size.minDimension
            drawPath(SplashSpec.letterA(side), accent, alpha = entrance.value, style = SplashSpec.AStyle(side))
        }
        SplashSpec.Bars.forEachIndexed { i, b ->
            Box(
                Modifier
                    .offset(x = size * b.left, y = size * b.top)
                    .size(width = size * b.width, height = size * b.height)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        val e = ((entrance.value - i * 0.08f) / 0.6f).coerceIn(0f, 1f)
                        val grow = FastOutSlowInEasing.transform(e)
                        val wave = if (reduce) 0f else sin((phase + i * 0.22f) * 2f * PI.toFloat()) * entrance.value
                        scaleY = lerp(0.35f, 1f, grow) * (1f + 0.07f * wave)
                        alpha = grow
                    }
                    .background(accent, RoundedCornerShape(percent = 50)),
            )
        }
    }
}

/**
 * Muncul dari bawah (16 dp) sambil memudar, 320 ms, setelah [delayMs]. Kurangi gerakan: hanya pudar 120 ms, tanpa
 * geser. Hanya `graphicsLayer` yang dianimasikan (tidak ada perubahan ukuran layout).
 */
@Composable
internal fun Reveal(
    delayMs: Int,
    content: @Composable () -> Unit,
) {
    val reduce = MvTheme.motion.reduce
    val easing = MvTheme.motion.standard
    val p = remember { Animatable(0f) }
    LaunchedEffect(reduce) {
        p.animateTo(1f, tween(if (reduce) 120 else 320, delayMillis = if (reduce) 0 else delayMs, easing = easing))
    }
    Box(
        Modifier.graphicsLayer {
            alpha = p.value
            translationY = if (reduce) 0f else 16.dp.toPx() * (1f - p.value)
        },
    ) { content() }
}

/** true = sudah diizinkan; false = sudah ditanya tapi belum diizinkan (tampilkan jalan ke pengaturan); null = belum ditanya. */
private fun permAnswer(
    granted: Boolean,
    asked: Boolean,
): Boolean? = if (granted) true else if (asked) false else null

/** Satu baris izin di halaman izin: [answer] null = belum ditanya, true = diizinkan, false = ditolak/dilewati. */
private class PermRow(
    val icon: ImageVector,
    val title: Int,
    val desc: Int,
    val answer: Boolean?,
    val onAllow: () -> Unit,
)

@Composable
private fun PermissionPage(
    notification: PermRow?,
    audio: PermRow?,
) {
    val c = MvTheme.colors
    Badge(BellIcon)
    Title(stringResource(R.string.welcome_perm_title))
    Body(stringResource(R.string.welcome_perm_body))
    Spacer(Modifier.height(20.dp))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOfNotNull(notification, audio).forEach { row ->
            Column(
                modifier = Modifier.fillMaxWidth().pressBounce().clip(OnbCardShape).background(c.card).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
                    MvIcon(row.icon, contentDescription = null, tint = c.onAccent, size = 26.dp)
                }
                BasicText(stringResource(row.title), style = MvTheme.type.rowTitle.copy(color = c.ink, textAlign = TextAlign.Center))
                BasicText(stringResource(row.desc), style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center))
                when (row.answer) {
                    null ->
                        MvButton(
                            text = stringResource(R.string.welcome_perm_allow),
                            onClick = row.onAllow,
                            minHeight = 40.dp,
                            horizontalPadding = 16.dp,
                        )
                    true ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            MvIcon(MvIcons.Check, contentDescription = null, tint = c.accent, size = MvTheme.dims.iconSmall)
                            BasicText(stringResource(R.string.welcome_perm_active), style = MvTheme.type.bodyMedium.copy(color = c.accent))
                        }
                    false ->
                        MvButton(
                            text = stringResource(R.string.welcome_perm_open_settings),
                            onClick = row.onAllow,
                            minHeight = 40.dp,
                            horizontalPadding = 16.dp,
                        )
                }
            }
        }
    }
}

@Composable
private fun PolicyPage(
    accepted: Boolean,
    onAccepted: (Boolean) -> Unit,
    onOpen: (String) -> Unit,
) {
    val c = MvTheme.colors
    Badge(ShieldIcon)
    Title(stringResource(R.string.welcome_policy_title))
    Spacer(Modifier.height(16.dp))
    val terms = com.musicverse.shared.legal.LegalDocs.Terms
    val termsScroll = rememberScrollState()
    var read by rememberSaveable { mutableStateOf(accepted) }
    LaunchedEffect(termsScroll.canScrollForward) { if (!termsScroll.canScrollForward) read = true }
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .height((androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.45f).dp)
                .clip(OnbCardShape).background(c.card).verticalScroll(termsScroll).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BasicText(terms.intro, style = MvTheme.type.body.copy(color = c.ink))
        terms.sections.forEach { section ->
            BasicText(section.title, style = MvTheme.type.button.copy(color = c.ink))
            section.body.forEach { block ->
                val text =
                    when (block) {
                        is com.musicverse.shared.legal.LegalBlock.Paragraph -> block.text
                        is com.musicverse.shared.legal.LegalBlock.Bullets -> block.items.joinToString("\n") { "• $it" }
                    }
                BasicText(text, style = MvTheme.type.body.copy(color = c.inkMuted))
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    val tick by animateFloatAsState(if (accepted) 1.25f else 1f, spring(dampingRatio = 0.4f), label = "tick")
    androidx.compose.animation.AnimatedContent(
        targetState = read,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        label = "termsRead",
    ) { done ->
    if (!done) Body(stringResource(R.string.ob_terms_read_first)) else Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(value = accepted, role = Role.Checkbox, onValueChange = onAccepted)
                .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = tick
                    scaleY = tick
                }.clip(RoundedCornerShape(6.dp))
                .background(if (accepted) c.accent else c.inkFaint.copy(alpha = 0.3f)),
            contentAlignment = Alignment.Center,
        ) {
            if (accepted) MvIcon(MvIcons.Check, contentDescription = null, tint = c.onAccent, size = 18.dp)
        }
        BasicText(
            stringResource(R.string.ob_terms_check),
            style = MvTheme.type.body.copy(color = c.ink),
            modifier = Modifier.weight(1f),
        )
    }
    }
    Row(
        modifier = Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        LinkText(stringResource(R.string.welcome_policy_privacy)) { onOpen("privacy") }
        LinkText(stringResource(R.string.welcome_policy_terms)) { onOpen("terms") }
    }
}

@Composable
private fun LinkText(
    text: String,
    onClick: () -> Unit,
) {
    BasicText(
        text,
        style = MvTheme.type.bodyMedium.copy(color = MvTheme.colors.accent, textDecoration = TextDecoration.Underline),
        modifier =
            Modifier
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 12.dp),
    )
}
