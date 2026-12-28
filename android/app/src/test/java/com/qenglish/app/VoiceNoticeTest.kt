package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The interviewer's voice, when the server cannot speak.
 *
 * The allowance being spent for the day is not a fault and must not read like one; the server not
 * answering is a fault. Both must say which voice the learner is hearing, in a sentence, because a
 * silent downgrade to the phone's voice is exactly what he rejected.
 */
class VoiceNoticeTest {
    @Test
    fun a_spent_allowance_says_so_and_says_it_comes_back() {
        val notice = voiceNoticeFor(ApiFailure(429, "Server voice unavailable"))
        assertTrue(notice, notice.contains("used up for today"))
        assertTrue(notice, notice.contains("comes back tomorrow"))
        assertTrue(notice, notice.contains("phone's voice"))
    }

    @Test
    fun a_server_that_does_not_answer_is_named_as_a_fault() {
        val notice = voiceNoticeFor(java.io.IOException("timeout"))
        assertTrue(notice, notice.contains("not answering"))
        assertTrue(notice, notice.contains("phone's voice"))
        assertEquals(false, notice.contains("tomorrow"))
    }

    @Test
    fun no_notice_reads_like_a_status_code() {
        listOf(ApiFailure(429, "x"), ApiFailure(503, "x"), java.io.IOException("x")).forEach {
            val notice = voiceNoticeFor(it)
            assertEquals(notice, false, notice.contains("429") || notice.contains("503"))
        }
    }
}
