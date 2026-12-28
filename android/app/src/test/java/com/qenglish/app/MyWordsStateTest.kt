package com.qenglish.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * My own words: the phone's own reading of a work line, the local history, and the interview bank
 * that has to survive more than one pass.
 */
class MyWordsStateTest {
    @Test
    fun aComplaintIsNamedAsAComplaint() {
        val c = MyWordsCoach.read("You didn't send the report again and the quality is unacceptable. This is bad.")
        assertTrue(c.flags.contains("you didn't"))
        assertTrue(c.notes.any { it.contains("complaint") })
        assertTrue(c.notes.any { it.contains("No number") })
        assertFalse(c.flags.isEmpty())
    }

    @Test
    fun aFactualLineWithAnAskPasses() {
        val c = MyWordsCoach.read("In lot LN-2412 we found 3 covers with a 12 mm scratch on the A-surface against the 5 mm limit in WI-QA-01. Please confirm your containment plan and the replacement date by 15 April.")
        assertTrue(c.notes.toString(), c.notes.any { it.contains("Short, factual") })
        assertTrue(c.flags.isEmpty())
    }

    @Test
    fun aLongSentenceAndArabicAreFlagged() {
        val long = MyWordsCoach.read("We inspected the lot and found several defects in different areas of the cover and we think the supplier should look at the process because this keeps happening on every delivery we receive from them and it costs us time on the line every single week of the month.")
        assertTrue(long.notes.any { it.contains("words per sentence") })
        val arabic = MyWordsCoach.read("اللوط فيه 3 عيوب على السطح A ومحتاجين إجراء تصحيحي من المورد بكرة")
        assertTrue(arabic.notes.any { it.contains("English") })
    }

    @Test
    fun theHistoryKeepsNewestFirstAndStopsAtTwenty() {
        var list: List<MyWordsEntry> = emptyList()
        repeat(25) { i ->
            list = MyWordsStore.add(list, MyWordsEntry("e$i", i.toLong(), "line $i", "fixed $i", "better $i", listOf("a → b")))
        }
        assertEquals(MyWordsStore.MAX, list.size)
        assertEquals("e24", list.first().id)
        assertEquals("e5", list.last().id)
        // Re-adding the same id replaces it instead of duplicating.
        list = MyWordsStore.add(list, MyWordsEntry("e24", 99L, "line 24 again", "fixed", "better", emptyList()))
        assertEquals(MyWordsStore.MAX, list.size)
        assertEquals("line 24 again", list.first().original)
    }

    @Test
    fun theHistoryRoundTripsAndSurvivesDamage() {
        val entries =
            listOf(
                MyWordsEntry("a", 1L, "original one", "corrected one", "professional one", listOf("x → y (rule)")),
                MyWordsEntry("b", 2L, "original two", "", "", emptyList()),
            )
        val back = MyWordsStore.parse(MyWordsStore.encode(entries))
        assertEquals(entries, back)
        assertTrue(MyWordsStore.parse("{broken").isEmpty())
        assertTrue(MyWordsStore.parse("{}").isEmpty())
        assertTrue(MyWordsStore.parse("").isEmpty())
    }

    @Test
    fun theBackendFieldsBecomeOneEntry() {
        val raw =
            JSONObject(
                """{"feedback":{"corrected_text":"In lot 12 we found 3 defects.","professional_text":"Lot 12: 3 defects against the 5 mm limit.","errors":[{"original":"we find","corrected":"we found","rule_en":"Past tense for a completed inspection."}]}}""",
            )
        val entry = MyWordsCoach.read(raw)!!
        assertEquals("In lot 12 we found 3 defects.", entry.corrected)
        assertEquals("Lot 12: 3 defects against the 5 mm limit.", entry.professional)
        assertEquals(1, entry.issues.size)
        assertTrue(entry.issues.first().contains("Past tense"))
        assertNull(MyWordsCoach.read(JSONObject("{}")))
        assertNull(MyWordsCoach.read(JSONObject("""{"feedback":{}}""")))
    }

    @Test
    fun theInterviewBankHasMoreThanOnePassInIt() {
        assertTrue("bank too small: ${INTERVIEW_QUESTIONS.size}", INTERVIEW_QUESTIONS.size >= 20)
        assertEquals(INTERVIEW_QUESTIONS.size, INTERVIEW_QUESTIONS.map { it.id }.distinct().size)
        val tracks = INTERVIEW_QUESTIONS.groupBy { it.track }
        listOf("IQC", "SQE", "8D", "Gulf").forEach { track ->
            assertTrue("$track has ${tracks[track]?.size ?: 0} questions", (tracks[track]?.size ?: 0) >= 4)
        }
        INTERVIEW_QUESTIONS.forEach { q ->
            assertTrue("${q.id} too few points", q.points.size >= 3)
            assertTrue("${q.id} empty point", q.points.all { it.words.isNotEmpty() && it.label.isNotBlank() })
        }
    }
}
