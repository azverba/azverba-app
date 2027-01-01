package com.qenglish.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit

/**
 * A Refresh tapped while that path is already being fetched joins the work instead of vanishing.
 *
 * Today's Refresh re-runs the screen's load, which asks cacheGetWaking again. While a refresh for
 * that path was in flight the repository returned without attaching the new caller, so the tap
 * looked ignored, and the screen - which had just cleared its failure flags for the new ask - never
 * heard how the work it asked for ended. These two runs hold the repository to that contract: the
 * second caller hears the same outcome with no second request, and a tap while signed out asks
 * nobody.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RefreshMidFlightTest {
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository
    private var now = 0L

    /** The server answers from the fixtures only while this is set. */
    @Volatile private var answering = false
    private val paths = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val fixtures: JSONObject by lazy {
        JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
    }

    /** Parks the cold-start retry mid-budget, so "in flight" is a state and not a race. */
    private val midFlight = CompletableDeferred<Unit>()

    private fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

    private fun await(millis: Long, cond: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < deadline) {
            idle()
            if (cond()) return true
            Thread.sleep(20)
        }
        idle()
        return cond()
    }

    @Before fun start() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    val path = r.requestUrl!!.encodedPath
                    paths.add(path)
                    if (!answering)
                        return MockResponse()
                            .setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("{\"detail\":\"Synthetic sleeping server\"}")
                    val value = fixtures.getJSONObject("get").optJSONObject(path)
                    return if (value != null)
                        MockResponse()
                            .setResponseCode(value.getInt("status"))
                            .setHeader("Content-Type", "application/json")
                            .setBody(value.get("body").toString())
                    else
                        MockResponse()
                            .setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("{\"detail\":\"Unconfigured synthetic route\"}")
                }
            }
        server.start()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("learning.db")
        repo = Repository(context)
        val wire = Retrofit.Builder().baseUrl(server.url("/"))
            .client(okhttp3.OkHttpClient.Builder().callTimeout(3, TimeUnit.SECONDS).build())
            .build().create(Wire::class.java)
        fun set(name: String, value: Any) {
            Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
        }
        set("wire", wire); set("auth", wire); set("owner", "synthetic-refresh-mid-flight")
        set(
            "session",
            JSONObject().put("access_token", "synthetic-not-a-live-token")
                .put("expires_local", System.currentTimeMillis() + 3_600_000),
        )
        set("signedIn", true)
        repo.coldStartClock = { now }
        repo.coldStartAttemptMs = 300L
        repo.coldStartBudgetMs = 900L
        // The saved copy a previous open would have left, written through the app's own read.
        answering = true
        runBlocking { repo.cacheGetWaking("today", {}) {} }
        answering = false
        now = 0
        paths.clear()
        repo.coldStartPause = { ms ->
            now += ms
            midFlight.await()
        }
    }

    @After fun stop() {
        server.shutdown()
        ApplicationProvider.getApplicationContext<android.content.Context>().deleteDatabase("learning.db")
    }

    @Test
    fun aSecondAskWhileThePathIsInFlightHearsTheSameOutcomeAndAsksNobodyAgain() {
        var firstFresh: String? = null
        var secondFresh: String? = null
        var firstFailed = false
        var secondFailed = false
        runBlocking {
            repo.cacheGetWaking("today", {}, { firstFresh = it }, { firstFailed = true })
            // The learner's tap, while that fetch is parked inside its budget and still running.
            repo.cacheGetWaking("today", {}, { secondFresh = it }, { secondFailed = true })
        }
        // Let the parked retry finish the budget with no answer.
        midFlight.complete(Unit)
        assertTrue("the first caller must hear the failure", await(20_000) { firstFailed })
        assertTrue(
            "the second caller asked for the same work and must hear the same outcome",
            await(5_000) { secondFailed },
        )
        assertNull(firstFresh)
        assertNull(secondFresh)
        assertEquals("one fetch for the path, not two", 1, paths.count { it == "/today" })
    }

    @Test
    fun anAskWhileSignedOutStartsNothing() {
        Repository::class.java.getDeclaredField("signedIn").apply { isAccessible = true }.set(repo, false)
        var failed = false
        var fresh: String? = null
        runBlocking { repo.cacheGetWaking("today", {}, { fresh = it }, { failed = true }) }
        repeat(20) {
            idle()
            Thread.sleep(10)
        }
        assertFalse("a signed-out tap must not report a failure", failed)
        assertNull(fresh)
        assertEquals("and must ask nobody", 0, paths.count { it == "/today" })
    }
}
