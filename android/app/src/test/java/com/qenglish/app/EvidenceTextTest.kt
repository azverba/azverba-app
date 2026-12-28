package com.qenglish.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class EvidenceTextTest {
    @Test fun structuredEvidenceIsReadableAndKeepsItsValues() {
        val value=JSONObject().put("tag","past_simple").put("items",2).put("accuracy",0.5).put("below_own_level",true)
        val text=weaknessText(value)
        assertTrue(text.contains("Past simple"))
        assertTrue(text.contains("2 checks"))
        assertTrue(text.contains("50% accuracy"))
        assertTrue(text.contains("at or below"))
        assertFalse(text.contains("{"))
    }
    @Test fun singleCheckDoesNotClaimBelowLevelWithoutFlag() {
        val text=weaknessText(JSONObject().put("tag","articles").put("items",1).put("accuracy",0.0).put("below_own_level",false))
        assertTrue(text.contains("1 check"));assertTrue(text.contains("0% accuracy"));assertFalse(text.contains("below"))
    }
    @Test fun legacyTextIsKeptAndMissingEvidenceDoesNotInventAccuracy() {
        assertEquals("Review articles",weaknessText("Review articles"))
        assertEquals("Articles",weaknessText(JSONObject().put("tag","articles")))
        assertEquals("",weaknessText(null))
    }
}
