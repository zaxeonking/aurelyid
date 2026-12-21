package com.musicverse.macrobenchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Membuat Baseline Profile hasil ukur. Syarat: aplikasi preview SUDAH dipasang dan Selamat Datang + izin sudah diselesaikan
 * sekali (data aplikasi tidak dihapus). Cara jalan dan menyalin hasilnya: lihat macrobenchmark/README.md.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() =
        rule.collect(packageName = TARGET_PACKAGE, includeInStartupProfile = true) {
            pressHome()
            startActivityAndWait()
            device.waitForIdle()
            fullJourney()
        }
}
