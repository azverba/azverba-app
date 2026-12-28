package com.qenglish.app

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo

/**
 * The eight sections sit behind "More for today" on Today: the first five minutes belong to one
 * thing, not to a list of choices. Every walk into a section opens that one tap first, so the tests
 * follow the same path a learner does. Opening it twice does nothing.
 */
fun openMoreForToday(compose: ComposeTestRule) {
    compose.waitForIdle()
    if (compose.onAllNodesWithTag("section-index").fetchSemanticsNodes().isNotEmpty()) return
    if (compose.onAllNodesWithTag("more-for-today").fetchSemanticsNodes().isEmpty()) return
    compose.onNodeWithTag("more-for-today").performScrollTo().performClick()
    compose.waitForIdle()
    repeat(4) { Thread.sleep(40); compose.waitForIdle() }
}
