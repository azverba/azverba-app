package com.qenglish.app

import com.qenglish.app.judge.Pause
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 0.32 interview on its own: the clock ends it, the questions circle back to what he left thin,
 * the weaknesses come from his own answers, and the two-week plan is built from them and keeps its
 * ticks. No Compose, no phone, no network.
 */
class Interview032Test {
    private fun attempt(
        index: Int,
        transcript: String,
        words: Int = transcript.split(" ").size,
        seconds: Int = 30,
        missing: List<String> = emptyList(),
        notes: List<String> = emptyList(),
        fillers: Map<String, Int> = emptyMap(),
        longestPause: Int = 0,
        score: Int = 50,
    ): SpokenAttempt =
        SpokenAttempt(
            index = index,
            transcript = transcript,
            seconds = seconds,
            words = words,
            wpm = Fluency.wpm(words, seconds),
            fillers = fillers,
            pauses = if (longestPause > 0) listOf(Pause("the", "lot", longestPause)) else emptyList(),
            longestPauseMs = longestPause,
            thinkMs = 500,
            covered = emptyList(),
            missing = missing,
            notes = notes,
            points = 4,
            clean = 50,
            score = score,
        )

    private fun turn(qid: String, attempt: SpokenAttempt): SpokenTurn =
        SpokenTurn(qid, InterviewPool.byId("sqe", qid)?.text ?: qid, "question", listOf(attempt))

    @Test fun theClockEndsTheInterviewAndTheQuestionsFollowWhatHeLeftThin() {
        val voice = FakeVoice()
        val ears = FakeEars()
        var now = 1_000L
        var done: SpokenSession? = null
        val engine =
            SpokenInterviewEngine(
                role = "sqe",
                voice = voice,
                ears = ears,
                clock = { now },
                publish = {},
                finish = { done = it },
                durationMs = 90_000L,
            )
        engine.start()
        var guard = 0
        while (done == null && guard++ < 30) {
            if (voice.pending != null) voice.finishSpeaking()
            now += 500
            // A thin answer: two short sentences, no numbers at all.
            now += 6_000
            ears.say("We checked the lot and told the supplier about it.")
            now += 2_500
            var ticks = 0
            while (done == null && voice.pending == null && ticks++ < 30) {
                now += 300
                engine.tick()
            }
            if (done == null) {
                now += 3_000
                engine.tick()
            }
        }
        val session = done!!
        assertTrue("should ask more than one question", session.turns.size >= 2)
        // The clock is the end of the interview: it cannot run past the limit by much.
        assertTrue("session ran ${session.seconds}s", session.seconds <= 100)
        // A thin answer pulls the next question back to the same thread.
        val first = InterviewPool.byId("sqe", session.turns[0].qid)!!
        val second = InterviewPool.byId("sqe", session.turns[1].qid)!!
        assertEquals("the second question should stay on the thin thread", first.thread, second.thread)
    }

    @Test fun theWeaknessesAreHisOwnAndThePlanIsBuiltFromThem() {
        val turns =
            listOf(
                turn(
                    "sqe-open",
                    attempt(
                        index = 1,
                        transcript = "We checked the lot and told the supplier about it.",
                        words = 10,
                        missing = listOf("puts a number on it", "says how he verified it"),
                        notes = listOf("Too short for an interview answer.", "You say \"we\" more than \"I\"."),
                        fillers = mapOf("um" to 3),
                        longestPause = 4_200,
                        score = 30,
                    ),
                ),
                turn(
                    "sqe-data",
                    attempt(
                        index = 1,
                        transcript = "The rate was 2000 ppm before and now it is zero over three months.",
                        words = 14,
                        missing = listOf("the period"),
                        score = 55,
                    ),
                ),
            )
        val weaknesses = WeaknessReport.analyse(turns)
        assertTrue(weaknesses.isNotEmpty())
        assertTrue(weaknesses.any { it.kind == "numbers" })
        assertTrue(weaknesses.any { it.kind == "we" })
        assertTrue(weaknesses.any { it.kind == "fillers" })
        assertTrue(weaknesses.all { it.count >= 1 })
        assertTrue("evidence should quote him", weaknesses.first { it.kind == "numbers" }.evidence.contains("checked the lot"))

        val plan = PlanBuilder.build("sqe", turns, weaknesses, 1_000L)
        assertEquals(14, plan.days.size)
        assertTrue(plan.days.first().focus.isNotEmpty())
        assertTrue(plan.days.first().questions.isNotEmpty())
        assertTrue(plan.days.all { it.drill.isNotEmpty() })

        val encoded = PlanStore.encode(plan)
        val back = PlanStore.parse(encoded)!!
        assertEquals(14, back.days.size)
        assertEquals(plan.days.first().focus, back.days.first().focus)
        val ticked = PlanStore.tick(back, 1, true)
        assertTrue(PlanStore.parse(PlanStore.encode(ticked))!!.days.first().done)
    }

    @Test fun aThinThreadIsFollowedEvenWhenItIsNotTheLastAnswer() {
        // Two thin answers on different threads: the planner goes back to the most recent thin one.
        val turns =
            listOf(
                turn("sqe-open", attempt(1, "We did the audit.", words = 4, missing = listOf("names the finding"))),
                turn("sqe-audit", attempt(1, "It was fine.", words = 3, missing = listOf("asks for evidence"))),
            )
        val asked = turns.map { it.qid }.toSet()
        val next = InterviewPlanner.next("sqe", turns, asked)
        assertTrue(next != null)
        assertTrue("should stay on a thin thread: ${next!!.thread}", next.thread in listOf("audit", "supplier"))
        assertTrue(next.id !in asked)
    }
}
