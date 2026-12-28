package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OneThingPickerTest {
    private fun lesson(id: String = "l1", title: String = "NCR: describe defects without losing the facts", minutes: Int = 10) =
        JSONObject().put("id", id).put("title", title).put("minutes", minutes)
            .put("objective", "Choose active or passive voice and keep part, lot, quantity and inspection stage explicit.")
            .put("reason", "estimated B2 vs target C1 (gap 1.00)")

    private fun rec(vararg lessons: JSONObject) = JSONObject().put("lessons", JSONArray(lessons.toList()))

    private fun analytics(due: Int) = JSONObject().put("cards", JSONObject().put("due", due)).put("streak", 4)

    @Test fun hisNextLessonIsTheOneThing() {
        val t = OneThingPicker.pick(rec(lesson()), analytics(40))!!
        assertEquals("lesson", t.kind)
        assertEquals("l1", t.detail)
        assertEquals(10, t.minutes)
        assertEquals("lesson", t.route)
        assertTrue(t.title, t.title.startsWith("NCR"))
        assertTrue(t.why, t.why.contains("part, lot, quantity"))
    }

    @Test fun withoutARecommendationTheDueWordsAre() {
        val t = OneThingPicker.pick(rec(), analytics(7))!!
        assertEquals("cards", t.kind)
        assertEquals("vocab", t.route)
        assertEquals("Review 7 saved words", t.title)
    }

    @Test fun oneDueWordReadsAsSingular() {
        assertEquals("Review 1 saved word", OneThingPicker.pick(rec(), analytics(1))!!.title)
    }

    @Test fun withNothingWaitingThereIsNoThing() {
        assertNull(OneThingPicker.pick(rec(), analytics(0)))
        assertNull(OneThingPicker.pick(null, null))
    }

    @Test fun aLessonWithoutAnObjectiveFallsBackToItsReason() {
        val l = lesson().apply { remove("objective") }
        val t = OneThingPicker.pick(rec(l), analytics(0))!!
        assertTrue(t.why, t.why.contains("estimated B2"))
    }
}
