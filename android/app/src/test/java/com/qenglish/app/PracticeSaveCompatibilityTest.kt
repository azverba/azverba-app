package com.qenglish.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PracticeSaveCompatibilityTest {
    private fun legacy()=JSONObject().put("unit_id","status-a1").put("stage","first")
        .put("text","A fictional pending draft.").put("answers",JSONObject().put("0","K14").put("1","40"))
        .put("reflection","").put("baseline_client_id",JSONObject.NULL)
    private fun current()=legacy().put("model_exposure","unknown").put("content_version","0.5.0").put("rubric_version","0.5.0-features")
    @Test fun legacyPendingBodyIsNotChangedByAnUpgrade() {
        val original=legacy().toString()
        val got=PracticeSaveCompatibility.originalBodyIfUnchanged(current(),original)
        assertEquals(original,got.toString())
        assertFalse(got.has("model_exposure"))
    }
    @Test fun newlyOpenedModelDoesNotChangeAnUnacknowledgedRequest() {
        val original=current().put("model_exposure","not_opened_in_session").toString()
        val got=PracticeSaveCompatibility.originalBodyIfUnchanged(current().put("model_exposure","opened_before_save"),original)
        assertEquals("not_opened_in_session",got.getString("model_exposure"))
    }
    @Test fun answerOrderingIsNotAReasonToCreateASecondSave() {
        val original=legacy().toString()
        val newer=current().put("answers",JSONObject().put("1","40").put("0","K14"))
        assertEquals(original,PracticeSaveCompatibility.originalBodyIfUnchanged(newer,original).toString())
    }
    @Test fun editsAndRevisionLinksAreNewRequests() {
        val original=legacy().toString()
        val edited=current().put("text","A changed fictional draft.")
        assertSame(edited,PracticeSaveCompatibility.originalBodyIfUnchanged(edited,original))
        val revised=current().put("stage","revised").put("baseline_client_id","first-id").put("reflection","I corrected the scope.")
        assertSame(revised,PracticeSaveCompatibility.originalBodyIfUnchanged(revised,original))
    }
    @Test fun missingOrMalformedPendingStateDoesNotCrashOrPretendToMatch() {
        val newer=current()
        for(old in listOf("","not-json","{}",legacy().apply { remove("answers") }.toString())) {
            assertSame(newer,PracticeSaveCompatibility.originalBodyIfUnchanged(newer,old))
        }
    }
}
