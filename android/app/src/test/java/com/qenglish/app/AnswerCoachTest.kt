package com.qenglish.app

import org.junit.Assert.*
import org.junit.Test

class AnswerCoachTest {
    private val q = INTERVIEW_QUESTIONS.first { it.id == "iqc-sample" }

    @Test fun aFullAnswerCoversEveryElement() {
        val a = "I use the sampling plan agreed with the customer, ISO 2859-1 level two. The lot size sets the sample: 1200 units means 80 samples. Critical, major and minor have separate AQLs, and the lot stays on hold until the result is recorded."
        val c = AnswerCoach.check(q, a)
        assertEquals(c.missing.toString(), 0, c.missing.size)
        assertEquals(q.points.size, c.covered.size)
        assertTrue(c.notes.toString(), c.notes.any { it.contains("Every element") })
    }

    @Test fun aShortVagueAnswerIsCalledOut() {
        val c = AnswerCoach.check(q, "We check some units and see if they are fine.")
        assertTrue(c.missing.isNotEmpty())
        assertTrue(c.notes.toString(), c.notes.any { it.contains("Too short") })
        assertTrue(c.notes.toString(), c.notes.any { it.contains("No number") })
        assertTrue(c.notes.toString(), c.notes.any { it.contains("\"we\"") })
    }

    @Test fun fillerWordsAreNamed() {
        val c = AnswerCoach.check(q, "Um, I just, you know, check the lot like usual and then release it after a while when it looks fine to me and nothing is wrong.")
        assertTrue(c.notes.toString(), c.notes.any { it.contains("filler") })
    }

    @Test fun everyQuestionHasAtLeastThreeCheckableElements() {
        assertTrue(INTERVIEW_QUESTIONS.size >= 10)
        INTERVIEW_QUESTIONS.forEach { assertTrue(it.id, it.points.size >= 3) }
        assertTrue(INTERVIEW_QUESTIONS.map { it.track }.toSet().size >= 3)
    }
}
