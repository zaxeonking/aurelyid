package com.musicverse.macrobenchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Ukur sebelum/sesudah Baseline Profile: [None] = tanpa kompilasi (kasus terburuk, seperti pemasangan baru),
 * [Partial] = memakai baseline-prof.txt. Bandingkan frameDurationCpuMs P90/P99 dan frameOverrunMs.
 */
@RunWith(AndroidJUnit4::class)
class JankBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test fun startupNone() = startup(CompilationMode.None())

    @Test fun startupPartial() = startup(CompilationMode.Partial())

    @Test fun scrollNone() = scroll(CompilationMode.None())

    @Test fun scrollPartial() = scroll(CompilationMode.Partial())

    private fun startup(mode: CompilationMode) =
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = mode,
            startupMode = StartupMode.COLD,
            iterations = 5,
        ) {
            pressHome()
            startActivityAndWait()
        }

    private fun scroll(mode: CompilationMode) =
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = mode,
            startupMode = StartupMode.WARM,
            iterations = 5,
            setupBlock = {
                pressHome()
                startActivityAndWait()
            },
        ) {
            visit(*Labels.home)
            visit(*Labels.library)
            visit(*Labels.explore)
        }
}
