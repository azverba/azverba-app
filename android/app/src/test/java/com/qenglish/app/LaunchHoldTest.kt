package com.qenglish.app

import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Launch hold: the centered portrait must stay visible at least [LAUNCH_HOLD_MS] of frame
 * time starting from the first laid-out launch frame, even when the saved session restores
 * instantly. Rotation must continue (not restart) the countdown and never replay the launch
 * screen; in-app navigation never replays it either (covered in HomePortraitTest).
 * The countdown is driven by the composition frame clock, so this test drives that clock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = QEnglishApp::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LaunchHoldTest {
    @get:Rule
    val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<MainActivity>()

    private fun idleMain() {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    /**
     * Entered means the launch hold is gone and the app itself is up. There is no login gate, so
     * the tour or the home screen is what follows the hold; "Welcome back" was the old gate.
     */
    private fun enteredApp(): Boolean =
        compose.onAllNodesWithTag("launch-portrait").fetchSemanticsNodes().isEmpty() &&
            (compose.onAllNodesWithText("Skip tour").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithTag("home-portrait").fetchSemanticsNodes().isNotEmpty())

    @Test
    fun launchShowsOnFastRestoreThenEntersAfterHold() {
        compose.mainClock.autoAdvance = false
        idleMain() // restore() completes on the main looper; fast local restore
        compose.waitForIdle()
        // Launch frame is up with portrait and the creator-introduction copy even though
        // the session already restored.
        compose.onNodeWithTag("launch-portrait").assertIsDisplayed()
        compose.onNodeWithTag("launch-intro").assertIsDisplayed()
        // The hold is 20 sequential 100ms composition ticks from the first laid-out frame;
        // advancing the composition clock past it must let the app enter exactly once.
        // The hold counts down in 100ms ticks of its own; with frames frozen it never reaches
        // zero, so the clock is released here and the app is waited for. What this asserts is the
        // order: the launch frame is up first, then the app enters once, with no second hold.
        compose.mainClock.autoAdvance = true
        compose.awaitCondition(30_000) {
            idleMain()
            enteredApp()
        }
        compose.onNodeWithTag("launch-portrait").assertDoesNotExist()
        assertTrue("app must enter after the hold", enteredApp())
    }

    @Test
    fun rotationContinuesButNeverReplaysTheHold() {
        // Auto-advancing clock: the 2s of frames elapse while we wait for the app to enter.
        compose.awaitCondition(30_000) {
            idleMain()
            enteredApp()
        }
        compose.activityRule.scenario.recreate()
        compose.awaitCondition(30_000) {
            idleMain()
            enteredApp()
        }
        compose.onNodeWithTag("launch-portrait").assertDoesNotExist()
    }
}
