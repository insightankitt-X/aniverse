package app.aniverse.local.baselineprofile

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The six scenarios from docs/perf-before.md.
 *
 * Run against an installed benchmark build on a physical device:
 *   ./gradlew :baselineprofile:connectedBenchmarkAndroidTest
 *
 * These selectors use the visible labels (Home / Schedule / My List / Profile,
 * Search, Play). If the app is rebuilt with different copy, update the labels
 * here rather than weakening the measurement.
 */
@RunWith(AndroidJUnit4::class)
class Macrobenchmarks {

    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun coldStartup() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.COLD,
        iterations = 5,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
        device.wait(Until.hasObject(By.pkg(PACKAGE).depth(0)), 10_000)
    }

    @Test
    fun homeScroll() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        iterations = 5,
        setupBlock = {
            startActivityAndWait()
            device.wait(Until.hasObject(By.text("AniVerse")), 10_000)
        },
    ) {
        repeat(5) {
            swipeUp()
            Thread.sleep(150)
        }
    }

    @Test
    fun myListGridScroll() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        iterations = 5,
        setupBlock = {
            startActivityAndWait()
            device.findObject(By.text("My List"))?.click()
            device.wait(Until.hasObject(By.text("My List")), 5_000)
        },
    ) {
        repeat(5) {
            swipeUp()
            Thread.sleep(150)
        }
    }

    @Test
    fun tabSwitching() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        iterations = 5,
        setupBlock = {
            startActivityAndWait()
            device.wait(Until.hasObject(By.text("AniVerse")), 10_000)
        },
    ) {
        repeat(3) {
            listOf("Schedule", "My List", "Profile", "Home").forEach { tab ->
                device.findObject(By.text(tab))?.click()
                device.waitForIdle()
                Thread.sleep(120)
            }
        }
    }

    @Test
    fun searchTyping() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        iterations = 5,
        setupBlock = {
            startActivityAndWait()
            device.findObject(By.desc("Search"))?.click()
            device.wait(Until.hasObject(By.focused(true)), 5_000)
        },
    ) {
        device.executeShellCommand("input text 'frieren'")
        device.waitForIdle()
        Thread.sleep(1_200)
    }

    @Test
    fun openDetailsAndPlay() = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        iterations = 5,
        setupBlock = {
            startActivityAndWait()
            device.wait(Until.hasObject(By.text("AniVerse")), 10_000)
        },
    ) {
        // The hero exposes Play/Continue; either opens Details or the player.
        device.findObject(By.textContains("Continue"))?.click()
            ?: device.findObject(By.text("Play"))?.click()
            ?: device.findObject(By.desc("Play"))?.click()
        device.wait(Until.hasObject(By.text("Episodes")), 10_000)
        Thread.sleep(800)
    }

    private fun androidx.benchmark.macro.MacrobenchmarkScope.swipeUp() {
        device.swipe(
            device.displayWidth / 2,
            (device.displayHeight * 0.8f).toInt(),
            device.displayWidth / 2,
            (device.displayHeight * 0.25f).toInt(),
            24,
        )
    }

    private companion object {
        const val PACKAGE = "app.aniverse.local.benchmark"
    }
}
