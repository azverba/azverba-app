package com.qenglish.app

import kotlinx.coroutines.runBlocking
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Retrofit

class ContractTest {
    @Test
    fun dynamicUrlPreservesAuthQueryAndHeaders() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("{}"))
        server.start()
        try {
            val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
            assertTrue(
                wire
                    .post(
                        "auth/v1/token?grant_type=password",
                        mapOf("apikey" to "public"),
                        "{}".toRequestBody(),
                    )
                    .isSuccessful
            )
            val r = server.takeRequest()
            assertEquals("/auth/v1/token?grant_type=password", r.path)
            assertEquals("public", r.getHeader("apikey"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun speechQueryKeepsEncodedTarget() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("{}"))
        server.start()
        try {
            val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
            wire.post(
                "speech/check?target=lot+MB-204",
                mapOf("Authorization" to "Bearer test"),
                "audio".toRequestBody(),
            )
            assertEquals("lot MB-204", server.takeRequest().requestUrl!!.queryParameter("target"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun jsonHelpersHandleNullAndEmpty() {
        val o = obj("a" to null, "b" to "test")
        assertEquals("", o.s("a"))
        assertEquals("test", o.s("b"))
        assertEquals(0, o.a("missing").length())
        assertEquals("Quality terminology", "quality_terminology".human())
        assertEquals(1, JSONArray("[{},null,1]").objects().size)
    }
}

class ReminderTimeTest {
    @org.junit.Test
    fun chunksRespectProviderLimitAndKeepWords() {
        val input = ("supplier containment plan ".repeat(40)).trim()
        val parts = speechChunks(input)
        org.junit.Assert.assertTrue(parts.all { it.length in 1..200 })
        org.junit.Assert.assertEquals(input, parts.joinToString(" "))
        org.junit.Assert.assertEquals(3, speechChunks("x".repeat(450)).size)
    }

    @org.junit.Test
    fun nextReminderFollowsLocalDay() {
        val zone = java.time.ZoneId.of("Africa/Cairo")
        val before = java.time.ZonedDateTime.of(2026, 11, 21, 19, 59, 0, 0, zone)
        org.junit.Assert.assertEquals(21, DailyReminder.nextTime(before, 20, 0).dayOfMonth)
        org.junit.Assert.assertEquals(
            22,
            DailyReminder.nextTime(before.plusMinutes(1), 20, 0).dayOfMonth,
        )
    }

    @org.junit.Test
    fun reminderAcrossDstUsesWallClock() {
        val zone = java.time.ZoneId.of("America/New_York")
        val now = java.time.ZonedDateTime.of(2026, 3, 7, 21, 0, 0, 0, zone)
        val next = DailyReminder.nextTime(now, 20, 0)
        org.junit.Assert.assertEquals(20, next.hour)
        org.junit.Assert.assertEquals(8, next.dayOfMonth)
        org.junit.Assert.assertEquals(
            23,
            java.time.Duration.between(now.withHour(20), next).toHours(),
        )
    }
}
