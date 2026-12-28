package com.qenglish.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SentenceCoachStateTest {
    private val pack=JSONObject(javaClass.getResource("/sentence_coach07.json")!!.readText())
    @Test fun controlledCasesHaveOneKeyAndExplanationsInBothLanguages() {
        assertEquals(4,pack.a("modules").length())
        for(module in pack.a("modules").objects()) {
            assertEquals(2,module.a("cases").length())
            for(case in module.a("cases").objects()) {
                assertEquals(1,case.a("options").objects().count {it.optBoolean("correct")})
                assertNotEquals(case.s("review"),case.s("model"))
                for(field in listOf("record","rewrite_prompt","explanation","explanation_ar","focus","focus_ar"))assertTrue(case.s(field).isNotBlank())
                for(option in case.a("options").objects())for(field in listOf("text","text_ar","feedback","feedback_ar"))assertTrue(option.s(field).isNotBlank())
            }
        }
    }
    @Test fun correctingAfterFeedbackDoesNotEraseFirstCheckedChoice() {
        for(module in pack.a("modules").objects()) {
            var state=SentenceCoachState.fresh(module)
            for((index,case) in module.a("cases").objects().withIndex()) {
                state.put("index",index)
                val wrong=case.a("options").objects().first {!it.optBoolean("correct")}.s("id")
                val right=case.a("options").objects().first {it.optBoolean("correct")}.s("id")
                state=SentenceCoachState.change(state,obj("choice" to wrong,"first" to wrong,"checked" to true))
                assertFalse(SentenceCoachState.fits(case,state.a("cases").getJSONObject(index)))
                state=SentenceCoachState.change(state,obj("choice" to right,"checked" to true,"rewrite" to "My own repair, not automatically graded.","compared" to true))
                assertTrue(SentenceCoachState.fits(case,state.a("cases").getJSONObject(index)))
                assertEquals(wrong,state.a("cases").getJSONObject(index).s("first"))
                assertEquals(state.toString(),SentenceCoachState.parse(state.toString(),module)!!.toString())
            }
        }
    }
    @Test fun invalidStateIsRejectedAndExampleCannotOpenForAnEmptyRewrite() {
        val module=pack.a("modules").getJSONObject(0)
        assertNull(SentenceCoachState.parse("not json",module))
        for(field in listOf("version","index","cases")) {
            val state=SentenceCoachState.fresh(module);state.put(field,"invalid")
            assertNull(SentenceCoachState.parse(state.toString(),module))
        }
        val state=SentenceCoachState.fresh(module);state.a("cases").getJSONObject(0).put("compared",true)
        assertFalse(SentenceCoachState.parse(state.toString(),module)!!.a("cases").getJSONObject(0).optBoolean("compared"))
        state.a("cases").getJSONObject(0).put("rewrite","x".repeat(1001));assertNull(SentenceCoachState.parse(state.toString(),module))
    }
}
