package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The recogniser restart: the app listens again when the phone closes an utterance, so he can keep
 * talking in the same answer, but it stops and says so instead of looping for ever.
 */
class RecogniserRestartTest {

    @Test
    fun itKeepsListeningThroughTheLimit() {
        val rule = RecogniserRestarts()
        repeat(RecogniserRestarts.LIMIT) { assertTrue("restart ${it + 1} should be allowed", rule.again()) }
        assertEquals(RecogniserRestarts.LIMIT, rule.used)
        assertFalse("the rule must stop at the limit", rule.again())
    }

    @Test
    fun aNewAnswerStartsWithAFullBudgetAgain() {
        val rule = RecogniserRestarts()
        repeat(RecogniserRestarts.LIMIT) { rule.again() }
        rule.reset()
        assertEquals(0, rule.used)
        assertTrue(rule.again())
    }

    @Test
    fun aBusyRecogniserDoesNotCountAgainstHim() {
        val rule = RecogniserRestarts(limit = 2)
        assertTrue(rule.again())
        assertTrue(rule.again())
        rule.forget()
        assertTrue("after a busy error he gets the budget back", rule.again())
        assertTrue(rule.again())
        assertFalse(rule.again())
    }
}
