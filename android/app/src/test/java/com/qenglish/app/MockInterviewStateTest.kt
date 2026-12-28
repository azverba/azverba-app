package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mock interview's decisions: which question comes next, what the follow-up reacts to, the
 * score, the three things to work on, and the session store.
 */
class MockInterviewStateTest {
    private val strong =
        "In lot LN-2412 we found 3 covers with a 12 mm scratch against the 5 mm limit in WI-QA-01. " +
            "I put the lot on hold, wrote the NCR and asked the supplier for an 8D. I owned the containment step: " +
            "we sorted 100% of the stock on the line and in the warehouse, 840 pieces, and I kept the photos and the " +
            "sorting record as evidence. After the fixture change the next three lots came in clean, so I closed it."

    @Test
    fun theOpeningIsTheFirstQuestionOfTheSession() {
        val q = MockCoach.opening("iqc")
        assertEquals("opening", q.kind)
        assertTrue(q.points.size >= 3)
        assertTrue(q.text.isNotBlank())
        // Every role has its own opening.
        assertEquals(4, listOf("iqc", "sqe", "8d", "gulf").map { MockCoach.opening(it).id }.distinct().size)
    }

    @Test
    fun naming8dBringsTheStepAndEvidenceFollowUp() {
        val q = MockCoach.followUp("We used 8D on it and closed it with the supplier.", emptySet())
        assertNotNull(q)
        assertEquals("fu-8d-step", q!!.id)
        assertEquals("follow-up", q.kind)
        assertTrue(q.text.contains("step", ignoreCase = true))
        // Once asked, it is not asked again.
        assertFalse(MockCoach.followUp("We used 8D on it and closed it with the supplier.", setOf("fu-8d-step"))?.id == "fu-8d-step")
    }

    @Test
    fun aThinAnswerAsksForTheWholeStory() {
        assertEquals("fu-short", MockCoach.followUp("I checked the lot.", emptySet())?.id)
        // A full answer is never answered with "that is thin".
        assertFalse(MockCoach.followUp(strong, emptySet())?.id == "fu-short")
    }

    @Test
    fun samplingAndAuditsGetTheirOwnFollowUps() {
        assertEquals("fu-sampling-number", MockCoach.followUp("I used the AQL sampling plan, level II, on every lot that week.", emptySet())?.id)
        assertEquals("fu-audit-finding", MockCoach.followUp("During the audit I found two nonconformities in the calibration records.", emptySet())?.id)
        assertEquals("fu-root-cause", MockCoach.followUp("The root cause was the handling after painting, we found it with 5 why.", emptySet())?.id)
        // Sorting the stock is containment, and that is what an interviewer asks about next.
        assertEquals("fu-containment", MockCoach.followUp("We sorted the stock and told the supplier to improve the process quickly.", emptySet())?.id)
        assertEquals("fu-no-number", MockCoach.followUp("The supplier promised to improve the process and I trusted their answer that day.", emptySet())?.id)
    }

    @Test
    fun aSessionIsSixQuestionsAndAsksThreeFollowUps() {
        val asked = mutableSetOf<String>()
        var q = MockCoach.opening("sqe")
        asked.add(q.id)
        val kinds = mutableListOf(q.kind)
        val ids = mutableListOf(q.id)
        var answer = strong
        while (ids.size < MockCoach.SIZE) {
            val next = MockCoach.next("sqe", answer, asked.toSet(), q.kind)
            assertNotNull("ran out of questions at ${ids.size}", next)
            q = next!!
            asked.add(q.id)
            ids.add(q.id)
            kinds.add(q.kind)
            answer = if (q.kind == "follow-up") "I did it myself: I held the lot, wrote the record and checked the next three lots with 40 pieces each." else strong
        }
        assertEquals(6, ids.size)
        assertEquals(6, ids.distinct().size)
        assertEquals(3, kinds.count { it == "follow-up" })
        assertEquals(1, kinds.count { it == "opening" })
    }

    @Test
    fun theScoreFollowsCoverageAndTheBandNamesIt() {
        val weak =
            listOf(
                MockTurn("a", "q", "I checked it.", 4, emptyList(), listOf("a", "b", "c", "d"), listOf("Too short for an interview answer. Aim for 60 to 120 words."), 3, 5),
            )
        val good =
            listOf(
                MockTurn("a", "q", strong, 4, listOf("a", "b", "c", "d"), emptyList(), emptyList(), 74, 80),
                MockTurn("b", "q", strong, 4, listOf("a", "b", "c", "d"), emptyList(), emptyList(), 74, 70),
            )
        assertTrue(MockCoach.score(good) > MockCoach.score(weak))
        assertTrue(MockCoach.score(good) >= 80)
        assertEquals("Strong for a first pass", MockCoach.band(90))
        assertEquals("Getting there", MockCoach.band(70))
        assertEquals("Needs work", MockCoach.band(40))
        assertEquals(0, MockCoach.score(emptyList()))
    }

    @Test
    fun theThreeThingsComeFromTheMostRepeatedMisses() {
        val turns =
            listOf(
                MockTurn("a", "q", strong, 4, listOf("x"), listOf("names the evidence", "says how closure was checked"), emptyList(), 60, 40),
                MockTurn("b", "q", strong, 4, listOf("x"), listOf("names the evidence", "the period"), emptyList(), 60, 40),
                MockTurn("c", "q", strong, 4, listOf("x"), listOf("names the evidence"), emptyList(), 60, 40),
            )
        val three = MockCoach.topThree(turns)
        assertEquals(3, three.size)
        assertEquals("names the evidence", three.first())
    }

    @Test
    fun theThreeThingsAreWrittenAsAdviceHeCanActOn() {
        assertEquals("Make sure you name the sampling plan.", MockCoach.advice("names the sampling plan"))
        assertEquals("Make sure you check the documents first.", MockCoach.advice("checks the documents first"))
        assertEquals("Make sure you separate the defect classes.", MockCoach.advice("separates the defect classes"))
        assertEquals("Cover the period.", MockCoach.advice("the period"))
        assertEquals(
            "Too short for an interview answer. Aim for 60 to 120 words.",
            MockCoach.advice("Too short for an interview answer. Aim for 60 to 120 words."),
        )
    }

    @Test
    fun theSessionStoreKeepsTheLastFiveAndRoundTrips() {
        var list: List<MockSession> = emptyList()
        repeat(7) { i ->
            list =
                MockStore.add(
                    list,
                    MockSession("s$i", "iqc", i.toLong(), 600 + i, 50 + i, listOf(MockTurn("q$i", "question $i", "answer $i", 4, listOf("a"), listOf("b"), emptyList(), 40, 30))),
                )
        }
        assertEquals(MockStore.MAX, list.size)
        assertEquals("s6", list.first().id)
        val back = MockStore.parse(MockStore.encode(list))
        assertEquals(list.size, back.size)
        assertEquals("s6", back.first().id)
        assertEquals("answer 6", back.first().turns.first().answer)
        assertEquals(56, back.first().score)
        assertEquals(emptyList<MockSession>(), MockStore.parse("not json at all"))
    }

    @Test
    fun everyFollowUpIsInTheBankSoAnAnswerCanBeRevised() {
        val all = MockCoach.allQuestions()
        assertTrue(all.size >= 12)
        assertTrue(all.map { it.id }.contains("fu-8d-step"))
        assertTrue(all.map { it.id }.contains("open-gulf"))
        assertNull(MockCoach.followUp("", setOf("fu-short", "fu-8d-step", "fu-sampling-number", "fu-audit-finding", "fu-containment", "fu-root-cause", "fu-team", "fu-number", "fu-no-number")))
    }
}
