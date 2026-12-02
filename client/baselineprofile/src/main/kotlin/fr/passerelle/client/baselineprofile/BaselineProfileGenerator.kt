package fr.passerelle.client.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates a Baseline Profile and Startup Profile for the Passerelle Android app.
 *
 * Exercises cold startup and the initial authentication screen without requiring a
 * live Passerelle server so profile collection works out of the box on any emulator.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect(
            packageName = "fr.passerelle.client",
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()

            // Wait for the Compose root UI and initial login screen to settle.
            device.wait(Until.hasObject(By.pkg(packageName).depth(0)), 5_000)
            device.waitForIdle()

            // Safely exercise scrollable content without triggering network requests.
            device.findObject(By.scrollable(true))?.let { scrollable ->
                scrollable.scroll(Direction.DOWN, 0.5f)
                device.waitForIdle()
                scrollable.scroll(Direction.UP, 0.5f)
                device.waitForIdle()
            }
        }
    }
}
