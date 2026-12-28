package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The interview grade failed three different ways in two days, and every one of them reached the
 * learner as the same sentence: "the AI is unavailable". These pin that the reason survives the
 * trip, and that what he reads matches what actually happened.
 */
class InterviewGradeTroubleTest {

    @Test
    fun theServersCodeDecidesTheReason() {
        assertEquals(GradeTrouble.SPENT_TODAY, GradeTroubleReader.read(429, """{"code":"budget_day"}"""))
        assertEquals(GradeTrouble.SPENT_THIS_MONTH, GradeTroubleReader.read(429, """{"code":"budget_month"}"""))
        assertEquals(GradeTrouble.SERVICE, GradeTroubleReader.read(503, """{"code":"provider"}"""))
        assertEquals(GradeTrouble.UNREADABLE, GradeTroubleReader.read(503, """{"code":"unreadable"}"""))
    }

    @Test
    fun anOlderServerWithoutACodeFallsBackToTheStatus() {
        assertEquals(GradeTrouble.SPENT_TODAY, GradeTroubleReader.read(429, """{"detail":"whatever"}"""))
        assertEquals(GradeTrouble.UNKNOWN, GradeTroubleReader.read(503, """{"detail":"whatever"}"""))
    }

    @Test
    fun aBodyThatIsNotJsonIsNotACrash() {
        assertEquals(GradeTrouble.UNKNOWN, GradeTroubleReader.read(500, "<html>gateway</html>"))
        assertEquals(GradeTrouble.UNKNOWN, GradeTroubleReader.read(0, ""))
    }

    @Test
    fun aSpentAllowanceIsNotOfferedAsARetry() {
        assertFalse(GradeTrouble.SPENT_TODAY.canRetry)
        assertFalse(GradeTrouble.SPENT_THIS_MONTH.canRetry)
        assertTrue(GradeTrouble.SERVICE.canRetry)
        assertTrue(GradeTrouble.UNREADABLE.canRetry)
        assertTrue(GradeTrouble.UNKNOWN.canRetry)
    }

    @Test
    fun everyReasonHasItsOwnWordsInBothLanguages() {
        val copies = GradeTrouble.values().map { GradeTroubleCopy.of(it) }
        assertEquals(GradeTrouble.values().size, copies.map { it.en }.toSet().size)
        for (copy in copies) {
            assertTrue(copy.en.isNotBlank())
            assertTrue(copy.ar.isNotBlank())
            assertNotEquals(copy.en, copy.ar)
            // A status code, or the provider's own vocabulary, is ours to read, not his.
            assertFalse(copy.en.contains("503"))
            assertFalse(copy.en.contains("429"))
            assertFalse(copy.en.contains("JSON"))
        }
    }

    @Test
    fun onlyTheUnknownCaseIsCalledUnavailable() {
        // "Unavailable" is the word that was wrong for the other four: the allowance is spent, the
        // service refused, or the answer was garbled. Each of those has a next step.
        val unavailable = GradeTrouble.values().filter { GradeTroubleCopy.of(it).en.contains("unavailable") }
        assertEquals(listOf(GradeTrouble.UNKNOWN), unavailable)
    }

    @Test
    fun theSpentCopiesSayWhatStillWorksAndWhenItComesBack() {
        val today = GradeTroubleCopy.of(GradeTrouble.SPENT_TODAY)
        assertTrue(today.en.contains("tomorrow"))
        assertTrue(today.en.contains("measured on the phone"))
        assertTrue(today.ar.contains("بكرة"))
        val month = GradeTroubleCopy.of(GradeTrouble.SPENT_THIS_MONTH)
        assertTrue(month.en.contains("month"))
        assertTrue(month.en.contains("measured on the phone"))
    }
}
