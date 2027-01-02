package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The Today line is a pure function of the data the app really has. */
class TodayBriefTest {

    private fun plan(vararg activities: JSONObject, due: Int = 0, target: Int = 45) =
        JSONObject()
            .put("date", "2026-12-19")
            .put("target_minutes", target)
            .put("actual_minutes", 0.0)
            .put("due_cards", due)
            .put("activities", JSONArray(activities.toList()))

    private fun activity(kind: String, minutes: Int, status: String = "pending") =
        JSONObject().put("kind", kind).put("planned_minutes", minutes).put("status", status).put("reason", "fixture")

    private fun sentenceCount(s: String) = s.split(". ").size

    @Test fun aGuestWithNoLocalWorkIsSentToLearn() {
        val d = TodayBrief.decide(null, null, planMissing = false, planUnavailable = false, signedOut = true)
        assertEquals("learn", d.sectionKey)
        assertTrue(d.sentence, d.sentence.contains("no account needed"))
    }

    @Test fun aGuestWhoFinishedIsAskedToSaveOrKeepGoing() {
        val one = TodayBrief.decide(null, null, planMissing = false, planUnavailable = false, signedOut = true, localFinished = 1)
        assertEquals("learn", one.sectionKey)
        assertTrue(one.sentence, one.sentence.contains("finished 1 lesson"))
        assertTrue(one.sentence, one.sentence.contains("sign in to save it or keep going as a guest"))
        val many = TodayBrief.decide(null, null, planMissing = false, planUnavailable = false, signedOut = true, localFinished = 3)
        assertTrue(many.sentence, many.sentence.contains("finished 3 lessons"))
        assertTrue(many.sentence, many.sentence.contains("save them"))
        assertTrue(one.sentenceAr, one.sentenceAr.contains("سجل دخول عشان تحفظه أو كمل كضيف"))
    }

    @Test fun withoutAPlanTheDecisionIsTheAssessment() {
        val d = TodayBrief.decide(null, null, planMissing = true, planUnavailable = false)
        assertEquals("progress", d.sectionKey)
        assertTrue(d.sentence, d.sentence.contains("finish the assessment"))
    }

    @Test fun anUnavailablePlanSaysSoInsteadOfInventingOne() {
        val d = TodayBrief.decide(null, null, planMissing = false, planUnavailable = true)
        assertEquals("today", d.sectionKey)
        assertTrue(d.sentence, d.sentence.contains("on hold until the plan loads"))
    }

    @Test fun theOpenActivityWithMostMinutesLeadsTheLine() {
        val d =
            TodayBrief.decide(
                plan(activity("grammar", 5), activity("writing", 25), activity("vocabulary", 10), due = 40),
                null, planMissing = false, planUnavailable = false,
            )
        assertEquals("learn", d.sectionKey)
        assertEquals(3, d.openActivities)
        assertEquals(3, d.totalActivities)
        assertEquals(40, d.dueCards)
        assertTrue(d.sentence, d.sentence.contains("start with writing for 25 minutes"))
        assertTrue(d.sentence, d.sentence.contains("the 2 activities still open"))
        assertEquals("one sentence only: ${d.sentence}", 1, sentenceCount(d.sentence))
        assertTrue(d.sentence.trim().endsWith("."))
    }

    @Test fun oneRemainingActivityReadsAsSingular() {
        val d =
            TodayBrief.decide(
                plan(activity("speaking", 12), activity("grammar", 5, status = "done")),
                null, planMissing = false, planUnavailable = false,
            )
        assertTrue(d.sentence, d.sentence.contains("the last thing your plan asks for today"))
    }

    @Test fun aSecondOpenActivityIsCountedInTheSingular() {
        val d =
            TodayBrief.decide(
                plan(activity("reading", 10), activity("listening", 5)),
                null, planMissing = false, planUnavailable = false,
            )
        assertTrue(d.sentence, d.sentence.contains("the 1 activity still open"))
    }

    @Test fun aFinishedPlanWithCardsDueClosesOnTheCards() {
        val d =
            TodayBrief.decide(
                plan(activity("grammar", 5, status = "done"), due = 12),
                null, planMissing = false, planUnavailable = false,
            )
        assertEquals("learn", d.sectionKey)
        assertTrue(d.sentence, d.sentence.contains("12 due cards"))
    }

    @Test fun aFinishedPlanWithNothingDueStops() {
        val d =
            TodayBrief.decide(
                plan(activity("grammar", 5, status = "skipped")),
                null, planMissing = false, planUnavailable = false,
            )
        assertEquals("progress", d.sectionKey)
        assertTrue(d.sentence, d.sentence.contains("stop here"))
    }

    @Test fun dueCardsFallBackToAnalyticsWhenThePlanOmitsThem() {
        val analytics = JSONObject().put("cards", JSONObject().put("due", 7))
        val d =
            TodayBrief.decide(
                JSONObject().put("activities", JSONArray()), analytics,
                planMissing = false, planUnavailable = false,
            )
        assertEquals(7, d.dueCards)
    }

    @Test fun theEightSectionsKeepThePlanOrder() {
        assertEquals(8, PLAN_SECTIONS.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8), PLAN_SECTIONS.map { it.number })
        assertEquals(
            listOf("Today", "Decide", "Supplier", "Inspect", "Report", "Reference", "Learn", "Progress"),
            PLAN_SECTIONS.map { it.title },
        )
        assertEquals("Today", PLAN_SECTIONS.first().title)
        assertEquals(1, PLAN_SECTIONS.count { it.state == SectionState.LIVE && it.key == "today" })
        assertTrue(PLAN_SECTIONS.first { it.key == "learn" }.state == SectionState.LIVE)
        assertTrue(PLAN_SECTIONS.first { it.key == "progress" }.state == SectionState.LIVE)
        assertTrue(PLAN_SECTIONS.first { it.key == "reference" }.state == SectionState.LIVE)
        // Every section on Today is built now, so nothing says "in the plan" any more.
        assertEquals(0, PLAN_SECTIONS.count { it.state == SectionState.PLANNED || it.state == SectionState.NEXT })
        assertEquals("decide-lot", planSection("decide")!!.route)
    }
}
