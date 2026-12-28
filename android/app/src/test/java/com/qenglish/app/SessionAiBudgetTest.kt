package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One interview is one AI request: the budget that enforces it, and the reading of the one reply
 * the whole session comes back in.
 */
class SessionAiBudgetTest {

    @Test
    fun anInterviewMayMakeTwoRequestsAndNoMore() {
        val budget = SessionAiBudget()
        assertFalse(budget.spent)
        assertTrue(budget.mayAsk())
        budget.charge()
        assertTrue(budget.mayAsk())
        budget.charge()
        assertFalse("the third request in one session must be refused", budget.mayAsk())
        assertTrue(budget.spent)
        assertEquals(2, budget.used)
    }

    @Test
    fun aRequestIsOnlyCountedOnceTheServerHasGradedSomething() {
        val budget = SessionAiBudget()
        // Asking is free: the count moves when the answer comes back graded, not when the button is
        // tapped. A failed request therefore leaves the session with both requests still to use.
        assertTrue(budget.mayAsk())
        assertTrue(budget.mayAsk())
        assertEquals(0, budget.used)
        budget.charge()
        assertEquals(1, budget.used)
        assertFalse("one graded request is spent", budget.spent)
    }

    @Test
    fun everyInterviewStartsWithItsOwnBudget() {
        val first = SessionAiBudget()
        first.charge()
        first.charge()
        assertTrue(first.spent)
        assertFalse("a new session is not limited by the last one", SessionAiBudget().spent)
    }

    @Test
    fun theSessionGradeIsReadPerAnswer() {
        val raw =
            JSONObject()
                .put("summary", "Clear answers; use the inspection vocabulary.")
                .put(
                    "turns",
                    JSONArray()
                        .put(
                            JSONObject().put("qid", "iqc-sample").put("note", "good")
                                .put("fixes", JSONArray().put(JSONObject().put("original", "I checked lot").put("corrected", "I inspected lot").put("why", "inspection"))),
                        )
                        .put(JSONObject().put("qid", "iqc-repeat").put("note", "").put("fixes", JSONArray())),
                )
        val grade = InterviewGradeReader.read(raw)!!
        assertEquals("Clear answers; use the inspection vocabulary.", grade.summary)
        assertEquals(2, grade.turns.size)
        assertEquals(1, grade.forQid("iqc-sample")!!.fixes.size)
        assertEquals("I inspected lot", grade.forQid("iqc-sample")!!.fixes.first().corrected)
        assertTrue(grade.forQid("iqc-repeat")!!.fixes.isEmpty())
        assertNull("an answer that was never asked is not graded", grade.forQid("not-asked"))
        assertFalse("a reply with no ungraded answer is a whole grade", grade.partial)
        assertEquals(2, grade.gradedCount)
    }

    @Test
    fun aReplyThatCameBackShortIsHalfAGradeNotNone() {
        // What the server sends when the model reply was cut off: the answers it finished, and the
        // rest marked not graded.
        val raw =
            JSONObject().put("summary", "Two answers graded.")
                .put(
                    "turns",
                    JSONArray()
                        .put(JSONObject().put("qid", "q1").put("graded", true).put("note", "clear").put("fixes", JSONArray()))
                        .put(JSONObject().put("qid", "q2").put("graded", false).put("note", "").put("fixes", JSONArray())),
                )
        val grade = InterviewGradeReader.read(raw)!!
        assertEquals(2, grade.turns.size)
        assertEquals(1, grade.gradedCount)
        assertTrue(grade.partial)
        assertFalse("an ungraded answer is kept, so it can be shown as not graded", grade.forQid("q2")!!.graded)
        assertTrue("an answer with nothing against it is still graded", grade.forQid("q1")!!.graded)
    }

    @Test
    fun aFixThatChangesNothingIsNotShown() {
        val raw =
            JSONObject().put(
                "turns",
                JSONArray().put(
                    JSONObject().put("qid", "q1").put("note", "")
                        .put("fixes", JSONArray()
                            .put(JSONObject().put("original", "same").put("corrected", "same"))
                            .put(JSONObject().put("original", "").put("corrected", "something"))),
                ),
            )
        val grade = InterviewGradeReader.read(raw)!!
        assertTrue("a fix that changes nothing, or has no original, is dropped", grade.turns.first().fixes.isEmpty())
    }

    @Test
    fun aReplyWithNothingInItIsNoGrade() {
        assertNull(InterviewGradeReader.read(JSONObject().put("turns", JSONArray())))
        assertNull(InterviewGradeReader.read(JSONObject()))
    }
}
