package com.qenglish.app

import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The launch-hold gate under a controlled composition clock: the portrait stays visible
 * for the full hold counted from the first laid-out launch frame, then the app enters.
 * Session restore is independent of the gate, so this test mounts the gate with an
 * instantly-ready fake state, the fast-restore case that used to flash the portrait.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LaunchGateTest {
    @get:Rule
    val compose =
        androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun gateHoldsPortraitFromFirstLayoutThenEnters() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            QEnglishTheme(dark = false, arabic = false) {
                val hold = rememberLaunchHoldState()
                if (hold.remainingMs > 0) {
                    Launch(AppState(), onFirstLayout = { hold.laidOut = true })
                } else {
                    Text("ENTERED")
                }
            }
        }
        compose.waitForIdle()
        // Instant restore: the launch frame is still up with portrait and intro copy.
        compose.onNodeWithTag("launch-portrait").assertIsDisplayed()
        compose.onNodeWithTag("launch-intro").assertIsDisplayed()
        // 1.9s of composition time: still holding.
        compose.mainClock.advanceTimeBy(1900)
        compose.waitForIdle()
        compose.onNodeWithTag("launch-portrait").assertIsDisplayed()
        // Past the 2s hold: enters.
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNodeWithTag("launch-portrait").assertDoesNotExist()
        compose.onNodeWithText("ENTERED").assertIsDisplayed()
    }
}
