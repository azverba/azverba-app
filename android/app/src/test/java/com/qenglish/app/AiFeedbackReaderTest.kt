package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AiFeedbackReaderTest {
    private fun payload(corrected: String, vararg errors: JSONObject) =
        JSONObject().put(
            "feedback",
            JSONObject().put("corrected_text", corrected).put("errors", JSONArray(errors.toList())),
        )

    private fun error(original: String, corrected: String, rule: String) =
        JSONObject().put("original", original).put("corrected", corrected).put("rule_en", rule)

    @Test fun itReadsTheCorrectedAnswerAndEachError() {
        val fix = AiFeedbackReader.read(
            payload(
                "I inspect the lot and hold it until the result is recorded.",
                error("I inspect lot", "I inspect the lot", "A singular countable noun needs an article."),
                error("hold it till", "hold it until", "\"Until\" is the standard preposition."),
            )
        )!!
        assertEquals("I inspect the lot and hold it until the result is recorded.", fix.corrected)
        assertEquals(2, fix.issues.size)
        assertEquals("I inspect lot", fix.issues[0].original)
        assertEquals("A singular countable noun needs an article.", fix.issues[0].why)
    }

    @Test fun atMostSixErrorsAreShown() {
        val errors = (1..9).map { error("wrong $it", "right $it", "rule $it") }.toTypedArray()
        assertEquals(6, AiFeedbackReader.read(payload("fixed", *errors))!!.issues.size)
    }

    @Test fun aPayloadWithoutFeedbackIsIgnored() {
        assertNull(AiFeedbackReader.read(JSONObject().put("submission", JSONObject())))
        assertNull(AiFeedbackReader.read(JSONObject().put("feedback", JSONObject())))
    }

    @Test fun anErrorWithOnlyACategoryStillExplains() {
        val e = JSONObject().put("original", "we done it").put("corrected", "we did it").put("category", "tense")
        val fix = AiFeedbackReader.read(payload("we did it", e))!!
        assertEquals("tense", fix.issues[0].why)
    }
}
