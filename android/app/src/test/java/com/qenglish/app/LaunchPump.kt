package com.qenglish.app

/**
 * Pumps the test clock past the 2s launch hold so tests that render the QEnglish root reach
 * the signed-in app. LaunchedEffect delay() is driven by the compose test clock under
 * Robolectric (the paused main looper's idleFor does not drain it), so the pump advances
 * mainClock with autoAdvance off, then restores it.
 * Order matters: waitForIdle first lets the launch frame lay out (which starts the hold),
 * then the clock advance drains the countdown ticks, then waitForIdle settles the
 * recomposition.
 */
fun throughLaunchHold(compose: androidx.compose.ui.test.junit4.ComposeTestRule) {
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    try {
        compose.mainClock.advanceTimeBy(LAUNCH_HOLD_MS + 500)
        compose.waitForIdle()
    } finally {
        compose.mainClock.autoAdvance = true
    }
}
