package com.musicverse.app.appearance

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.window.OnBackInvokedDispatcher

/**
 * Pembuka-ulang aplikasi sesudah ikon diganti (legacy `RelaunchActivity.java`). Berjalan di proses TERSENDIRI
 * (`android:process=":relaunch"`), jadi tetap hidup walau ROM menutup proses utama saat pintu peluncur berganti.
 * Dibuka SAAT aplikasi masih di depan (sistem mengizinkan); dari sini aplikasi dibuka lagi lewat ikon baru tanpa
 * bergantung pada izin "buka dari latar belakang" milik ROM. Menutup dirinya sendiri begitu selesai.
 *
 * Tampilannya layar penuh berlatar warna tema + ikon aplikasi (bukan transparan), jadi saat proses utama ditutup ROM
 * pengguna melihat aplikasi "dimulai ulang", bukan layar utama.
 */
class RelaunchActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var iconId: String? = null
    private var tries = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        iconId = intent?.getStringExtra(EXTRA_ICON)
        showRestartScreen()
        swallowBack()
        handler.postDelayed(::launch, FIRST_DELAY_MS)
    }

    /** Latar sama dengan latar jendela MainActivity (tanpa kedipan) dan ikon aplikasi di tengah. */
    private fun showRestartScreen() {
        val bg = AppearancePrefs.savedBg(this) ?: AppearancePrefs.DEFAULT_BG
        window.setBackgroundDrawable(ColorDrawable(bg))
        @Suppress("DEPRECATION")
        window.statusBarColor = bg
        @Suppress("DEPRECATION")
        window.navigationBarColor = bg
        val root = FrameLayout(this).apply { setBackgroundColor(bg) }
        try {
            val logo = ImageView(this).apply { setImageDrawable(packageManager.getApplicationIcon(packageName)) }
            val size = Math.round(96 * resources.displayMetrics.density)
            root.addView(logo, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
            logo.alpha = 0f
            logo.animate().alpha(1f).setDuration(220L).start()
        } catch (_: PackageManager.NameNotFoundException) {
            // Tanpa ikon: layar polos berlatar tema tetap menutupi layar utama.
        } catch (_: RuntimeException) {
        }
        setContentView(root)
    }

    private fun launch() {
        tries++
        try {
            val id = iconId
            val intent =
                if (id != null && tries <= MAX_TRIES - 2) {
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(ComponentName(this, "${LauncherIcons.ALIAS_PREFIX}$id"))
                } else {
                    packageManager.getLaunchIntentForPackage(packageName) ?: return finish()
                }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(intent)
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        } catch (_: ActivityNotFoundException) {
            retryOrFinish()
        } catch (_: SecurityException) {
            retryOrFinish()
        }
    }

    /** Alias baru belum aktif di sistem: coba lagi sebentar; menjelang habis percobaan pakai intent peluncur bawaan. */
    private fun retryOrFinish() {
        if (tries < MAX_TRIES) handler.postDelayed(::launch, RETRY_MS) else finish()
    }

    /** Activity ini hanya perantara sekejap: tombol Kembali diabaikan (API 33+ lewat callback, di bawahnya lewat override). */
    private fun swallowBack() {
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { }
        }
    }

    @Deprecated("Ignored: transient intermediate activity.")
    override fun onBackPressed() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ICON = "icon_id"

        /** Alias baru dinyalakan ±250 ms setelah activity ini dibuka; tunggu sampai sistem selesai mengurus perubahan itu. */
        private const val FIRST_DELAY_MS = 1100L
        private const val RETRY_MS = 400L
        private const val MAX_TRIES = 6
    }
}
