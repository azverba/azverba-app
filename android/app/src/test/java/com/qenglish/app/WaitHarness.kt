package com.qenglish.app

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick

/**
 * The one waiting harness for the Compose/Robolectric suite.
 *
 * Every test that waits goes through here instead of sleeping a fixed time or
 * hand-rolling a deadline loop. The reasons the old shapes flaked, and what
 * this file does about each:
 *
 *  * A fixed sleep (`Thread.sleep(60)` repeated) is a guess about a loaded CI
 *    runner. It is too short exactly when the runner is busy, which is when
 *    the failure then looks like a product bug. Here a test waits for the
 *    condition it is about to assert on, with a deadline that only decides
 *    when to give up and say so.
 *  * Compose's own clock and Robolectric's paused main looper are two queues.
 *    `waitUntil`/`waitForIdle` drain the first; work posted to Android's main
 *    looper (Room and Retrofit callbacks, Handler posts) stays queued in the
 *    second until something idles it. Tests used to inline
 *    `shadowOf(Looper.getMainLooper()).idle()` inside their conditions, each
 *    in its own spelling, and the ones that forgot waited on a queue nobody
 *    was draining. The pump lives here, once, and every wait runs it.
 *  * Timing is deterministic in the sense the suite can control: the paused
 *    looper is pumped explicitly rather than raced, no wait depends on a
 *    wall-clock duration elapsing for the app to be ready, and the only
 *    `Thread.sleep` left in the test sources is the poll interval below.
 *    The production guard refuses a new fixed sleep anywhere else.
 *
 * A wait that times out throws. It never returns quietly and lets the next
 * assertion fail for a reason that reads like a product bug, and it never
 * retries the test itself: a first failure still fails.
 */

private const val POLL_MS = 10L

/** Drain Robolectric's paused main looper: everything posted to Android Main runs now. */
fun pumpMainLooper() {
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
}

/**
 * Wait until [condition] holds, pumping the main looper between checks.
 *
 * Returns true when the condition held inside [timeoutMillis], false when it
 * did not. Callers that assert on the result keep their own message; callers
 * that simply need the state use [awaitCondition] and get a named timeout.
 */
fun conditionWithin(timeoutMillis: Long, condition: () -> Boolean): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (true) {
        pumpMainLooper()
        if (condition()) return true
        if (System.currentTimeMillis() >= deadline) {
            pumpMainLooper()
            return condition()
        }
        Thread.sleep(POLL_MS)
    }
}

/** Wait for [condition], or fail the test naming what never happened. */
fun awaitCondition(timeoutMillis: Long, description: String = "", condition: () -> Boolean) {
    if (!conditionWithin(timeoutMillis, condition)) {
        val what = if (description.isBlank()) "the awaited condition" else description
        throw AssertionError("$what did not hold within ${timeoutMillis}ms")
    }
}

/**
 * The Compose form: pump the main looper, let Compose settle, then check.
 *
 * This replaces `compose.waitUntil(timeout) { shadowOf(...).idle(); ... }`:
 * the condition is the same one the test asserts on next, and the looper
 * pump it used to carry inline is the harness's job now.
 *
 * Both queues are drained on every round, in that order. `waitUntil` idled
 * Compose on each iteration, and that idle is what runs recomposition and
 * `LaunchedEffect`; pumping only the main looper leaves a condition that
 * needs the composition to move waiting on a queue nobody is draining, so
 * it never holds and the wait times out naming nothing real. The second
 * pump runs whatever the settled composition posted back to Main before
 * the condition is read.
 */
fun ComposeTestRule.awaitCondition(timeoutMillis: Long, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (true) {
        pumpMainLooper()
        waitForIdle()
        pumpMainLooper()
        if (condition()) return
        if (System.currentTimeMillis() >= deadline) {
            pumpMainLooper()
            waitForIdle()
            pumpMainLooper()
            if (condition()) return
            throw AssertionError("the awaited condition did not hold within ${timeoutMillis}ms")
        }
        Thread.sleep(POLL_MS)
    }
}

/** Wait for the text the next line asserts on, not for a busy flag to drop. */
fun ComposeTestRule.awaitText(text: String, timeoutMillis: Long = 10_000) {
    awaitCondition(timeoutMillis) {
        onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
    waitForIdle()
}

/**
 * Click, then wait for the state the click is supposed to produce.
 *
 * The click alone proves nothing: the work it starts finishes on another
 * queue, and asserting immediately after `performClick()` reads whichever
 * frame happened to land. The condition is what the test asserts next.
 */
fun ComposeTestRule.clickThenAwait(
    node: SemanticsNodeInteraction,
    timeoutMillis: Long = 10_000,
    condition: () -> Boolean,
) {
    node.performClick()
    awaitCondition(timeoutMillis, condition)
    waitForIdle()
}

/**
 * Let background work land until the screen is quiet, instead of sleeping a
 * fixed drain (`repeat(10) { Thread.sleep(60); waitForIdle() }`).
 *
 * Both queues are drained on every round for [quietMillis], so a callback
 * that lands inside the window is processed and composed before this
 * returns, rather than being left queued behind a sleep that never pumped
 * the looper it was posted to. [timeoutMillis] bounds the whole drain.
 */
fun ComposeTestRule.settle(quietMillis: Long = 300, timeoutMillis: Long = 10_000) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    var quietSince = -1L
    while (true) {
        pumpMainLooper()
        waitForIdle()
        pumpMainLooper()
        val now = System.currentTimeMillis()
        if (quietSince < 0) quietSince = now
        if (now - quietSince >= quietMillis) return
        if (now >= deadline) {
            throw AssertionError("the screen did not go quiet within ${timeoutMillis}ms")
        }
        Thread.sleep(POLL_MS)
    }
}

/**
 * Watch for [millis] while pumping, running [check] on every round.
 *
 * This is the negative-assertion window ("nothing may replace the saved
 * copy", "the count must never read zero"): the duration is the point, so it
 * is named here once instead of being spelled as a sleep loop in each test,
 * and the looper is pumped throughout so the thing being watched for gets
 * every chance to happen and be caught.
 */
fun observeFor(millis: Long, check: () -> Unit = {}) {
    val deadline = System.currentTimeMillis() + millis
    while (true) {
        pumpMainLooper()
        check()
        if (System.currentTimeMillis() >= deadline) return
        Thread.sleep(POLL_MS)
    }
}

/** The Compose form of [observeFor]: Compose settles between checks too. */
fun ComposeTestRule.observeFor(millis: Long, check: () -> Unit = {}) {
    val deadline = System.currentTimeMillis() + millis
    while (true) {
        pumpMainLooper()
        waitForIdle()
        check()
        if (System.currentTimeMillis() >= deadline) return
        Thread.sleep(POLL_MS)
    }
}
