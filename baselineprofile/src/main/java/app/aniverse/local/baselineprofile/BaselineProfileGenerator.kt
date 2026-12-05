package app.aniverse.local.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates `app/src/main/baselineProfiles/baseline-prof.txt`.
 *
 * Run on a physical API 28+ device with the benchmark build installed:
 *   ./gradlew :baselineprofile:generateBaselineProfile
 *
 * The walk below intentionally covers cold start, the Home dynamic rows, the My List grid and
 * the Details -> episode path, because those are the frames the profile needs to precompile.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(
        packageName = PACKAGE,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.pkg(PACKAGE).depth(0)), 10_000)

        // Home: hero carousel and the first poster rows.
        repeat(3) {
            device.swipe(
                device.displayWidth / 2,
                (device.displayHeight * 0.8f).toInt(),
                device.displayWidth / 2,
                (device.displayHeight * 0.3f).toInt(),
                24,
            )
            Thread.sleep(200)
        }

        // My List grid and its list toggle.
        device.findObject(By.text("My List"))?.click()
        device.waitForIdle()
        repeat(4) {
            device.swipe(
                device.displayWidth / 2,
                (device.displayHeight * 0.8f).toInt(),
                device.displayWidth / 2,
                (device.displayHeight * 0.3f).toInt(),
                24,
            )
            Thread.sleep(200)
        }

        // Back to Home, then open the first detail page through Search.
        device.pressBack()
        device.waitForIdle()
        device.findObject(By.desc("Search"))?.click()
        device.wait(Until.hasObject(By.focused(true)), 5_000)
        device.executeShellCommand("input text 'anime'")
        Thread.sleep(1_500)
        device.pressEnter()
        Thread.sleep(1_500)
        device.swipe(
            device.displayWidth / 2,
            (device.displayHeight * 0.8f).toInt(),
            device.displayWidth / 2,
            (device.displayHeight * 0.5f).toInt(),
            24,
        )
    }

    private companion object {
        /** The benchmark variant of the app; build it with `:app:assembleBenchmark` first. */
        const val PACKAGE = "app.aniverse.local.benchmark"
    }
}
