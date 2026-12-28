package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReportPatternsTest {
    private fun engine()=ReportPatternEngine(JSONObject(javaClass.getResource("/report_patterns.json")!!.readText()))
    @Test fun sharedEnglishArabicAndBoundaryCases(){
        val cases=JSONArray(javaClass.getResource("/report_pattern_cases.json")!!.readText())
        cases.objects().forEach { c ->
            val r=engine().extract(c.s("input"))
            assertEquals(c.s("name"),c.a("ids").strings().toSet(),r.entries.map{it.id}.toSet())
            assertEquals(c.s("name"),c.a("numbers").strings(),r.numbers.map{it.value})
            if(c.has("inspection_matches"))assertEquals(c.optInt("inspection_matches"),r.entries.first{it.id=="inspection"}.matches)
        }
    }
    @Test fun longInputIsRejectedNotSilentlyTruncated(){
        assertEquals(0,engine().extract("x".repeat(12000)).entries.size)
        try { engine().extract("x".repeat(12001));fail("Expected a bounded input") }catch(expected:IllegalArgumentException){}
    }
    @Test fun onlyFirstTwentyNumberTokensAreReturned(){
        val r=engine().extract((0..20).joinToString(" "))
        assertEquals(20,r.numbers.size);assertTrue(r.truncatedNumbers)
        assertFalse(engine().extract((0..19).joinToString(" ")).truncatedNumbers)
    }
    @Test fun suggestionsDoNotTurnNegationIntoVerifiedClaims(){
        val r=engine().extract("Do not release. There is no hold approval.")
        assertTrue(r.entries.any{it.id=="release"})
        assertTrue(r.entries.first{it.id=="phrase-hold"}.term.contains("[status]"))
        assertTrue(r.entries.none{it.term.contains("has been released")})
    }
    @Test fun numberContextRemainsUnchangedAndLocal(){
        val text="Inspected 123 units.\nNot a 7% release guarantee."
        val r=engine().extract(text)
        assertEquals("Inspected 123 units.",r.numbers.first().context)
        assertEquals(listOf("123","7%"),r.numbers.map{it.value})
        assertTrue(r.entries.none{it.example.contains("123")||it.example.contains("7%")})
    }
}
