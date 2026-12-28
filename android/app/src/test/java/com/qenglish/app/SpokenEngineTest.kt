package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The spoken interview engine on its own, with a clock the test controls: no Compose, no phone.
 * This is the part that decides what was heard, when the answer ended, and what the numbers are.
 */
class SpokenEngineTest {
    private val answer =
        "In lot LN-2412 we found 3 covers with a 12 mm scratch against the 5 mm limit in WI-QA-01. " +
            "I put the lot on hold the same day and wrote the NCR. I owned the containment step of the 8D: " +
            "we sorted 840 pieces on the line and in the warehouse and I kept the photos as evidence. " +
            "After the fixture change the next three lots came in clean, so I closed it with the supplier."

    @Test fun aWholeCallIsAskedHeardJudgedAndFinishedWithoutATap() {
        val voice = FakeVoice()
        val ears = FakeEars()
        var now = 1_000L
        val states = mutableListOf<SpokenState>()
        var done: SpokenSession? = null
        val engine =
            SpokenInterviewEngine(
                role = "iqc",
                voice = voice,
                ears = ears,
                clock = { now },
                publish = { states.add(it) },
                finish = { done = it },
            )

        engine.start()
        assertEquals(1, voice.spoken.size)
        assertTrue(voice.spoken.first().contains("first ten minutes"))

        var guard = 0
        while (done == null && guard++ < 40) {
            // The interviewer finishes the question, then he answers.
            if (voice.pending != null) voice.finishSpeaking()
            now += 500
            assertTrue("the microphone should be open while he answers", ears.listening)
            val words = answer.split(" ")
            now += 9_000
            ears.say(words.subList(0, words.size / 3).joinToString(" "))
            now += 1_400
            ears.say(words.subList(0, words.size * 2 / 3).joinToString(" "))
            now += 18_000
            ears.say(answer)
            // Stop talking: the engine decides the answer is over on its own.
            var ticks = 0
            while (done == null && voice.pending == null && ticks++ < 40) {
                now += 300
                engine.tick()
            }
            if (done == null) {
                now += 3_000
                engine.tick()
            }
        }

        val session = done!!
        assertTrue("the interview should ask several questions: ${session.turns.size}", session.turns.size >= 6)
        assertEquals(session.turns.size, voice.spoken.size)
        assertTrue(voice.spoken[1] != voice.spoken[0])
        assertTrue(voice.spoken.size == voice.spoken.distinct().size)
        val first = session.turns.first().last!!
        assertTrue("words: ${first.words}", first.words > 50)
        assertTrue("wpm: ${first.wpm}", first.wpm in 60..200)
        assertTrue("fillers: ${first.fillers}", first.fillers.values.sum() >= 0)
        assertTrue("pause: ${first.pauses}", first.pauses.any { it.ms >= 1_200 })
        assertTrue("score: ${session.score}", session.score > 0)
        assertTrue("the report must carry a speed", session.wpm > 0)
    }

    @Test fun theSameQuestionCanBeSaidAgainAndBothAttemptsAreKept() {
        val voice = FakeVoice()
        val ears = FakeEars()
        var now = 10_000L
        var done: SpokenSession? = null
        var phase = ""
        val engine =
            SpokenInterviewEngine(
                role = "iqc",
                voice = voice,
                ears = ears,
                clock = { now },
                publish = { phase = it.phase },
                finish = { done = it },
                size = 1,
            )
        engine.start()
        voice.finishSpeaking()
        now += 5_000
        ears.say("Um, in lot LN-2412 we found three covers with a scratch, and uh, I put the lot on hold")
        now += 14_000
        ears.say("Um, in lot LN-2412 we found three covers with a scratch, and uh, I put the lot on hold the same day")
        // Stop talking and let the engine close the answer, but not advance yet.
        var ticks = 0
        while (phase != "scored" && ticks++ < 20) {
            now += 300
            engine.tick()
        }
        assertEquals("scored", phase)

        engine.again()
        assertEquals(2, voice.spoken.size)
        voice.finishSpeaking()
        now += 5_000
        ears.say("In lot LN-2412 we found 3 covers with a 12 mm scratch, so I put the lot on hold and wrote the NCR the same day")
        now += 8_000
        ears.say("In lot LN-2412 we found 3 covers with a 12 mm scratch against the 5 mm limit, so I put the lot on hold and wrote the NCR the same day")
        repeat(20) { now += 400; engine.tick() }
        now += 3_000
        engine.tick()

        val session = done!!
        val turn = session.turns.first()
        assertEquals(2, turn.attempts.size)
        assertTrue("first: ${turn.attempts[0].wpm} last: ${turn.attempts[1].wpm}", turn.attempts[1].wpm > turn.attempts[0].wpm)
        assertTrue("first: ${turn.attempts[0].fillerTotal} last: ${turn.attempts[1].fillerTotal}", turn.attempts[1].fillerTotal < turn.attempts[0].fillerTotal)
        assertTrue(turn.attempts[0].fillerTotal >= 2)
    }
}
