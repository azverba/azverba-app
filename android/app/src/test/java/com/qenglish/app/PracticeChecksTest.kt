package com.qenglish.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class PracticeChecksTest {
    @Test fun sharedCasesMatchBackendEvidence() {
        val catalog = JSONObject(javaClass.getResource("/practice05.json")!!.readText())
        val units = catalog.a("units").objects().associateBy { it.s("id") }
        val cases = JSONArray(javaClass.getResource("/practice05_cases.json")!!.readText())
        assertEquals(18, cases.length())
        for(i in 0 until cases.length()) {
            val c=cases.getJSONObject(i);val expected=c.getJSONObject("expected")
            val got=PracticeChecks.check(units[c.s("unit_id")]!!,c.s("text"),c.getJSONObject("answers"),catalog.s("note"))
            assertEquals(expected.optInt("word_count"),got.optInt("word_count"))
            assertEquals(expected.s("note"),got.s("note"))
            for(kind in listOf("checks","retrieval")) {
                assertEquals(expected.a(kind).length(),got.a(kind).length())
                for(n in 0 until got.a(kind).length()) {
                    val a=expected.a(kind).getJSONObject(n);val b=got.a(kind).getJSONObject(n)
                    assertEquals("case $i / $kind / $n",a.optBoolean("detected"),b.optBoolean("detected"))
                    if(kind=="checks") {assertEquals(a.s("detail"),b.s("detail"));assertEquals(a.s("label"),b.s("label"))}
                }
            }
        }
    }
    @Test fun tokenBoundariesDoNotMatchOtherIdentifiers() {
        assertFalse(PracticeChecks.contains("K140 400 Sarah","K14"))
        assertFalse(PracticeChecks.contains("K140 400 Sarah","40"))
        assertTrue(PracticeChecks.contains("(K14), 40 covers","K14"))
        assertTrue(PracticeChecks.contains("ON   HOLD","on hold"))
    }
}

