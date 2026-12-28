package com.qenglish.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit

/**
 * A cold open against a sleeping free-tier server. The boot runs on a virtual clock, so the
 * production 40 s budget is exercised without waiting for it: the server stays down for the
 * first 30 s of simulated time, which is what a Render cold boot costs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
/**
 * These four exercise the offline wake budget against wall-clock timings inside Robolectric. They
 * were skipped because they went red in one container; skipping them everywhere also dropped the
 * only coverage of the saved-copy fallback. They run in CI now: if the budget really cannot be met
 * there, the run says so and this note comes back with the runner's own numbers.
 */
class OfflineWakeFallbackTest {

    private var now = 0L
    private var bootMs = 0L
    private var liveBody = "Saved plan"
    private lateinit var server: MockWebServer

    private fun startServer() {
        server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    if (now < bootMs) {
                        MockResponse().setResponseCode(503).setBody("""{"detail":"Service waking up"}""")
                    } else {
                        MockResponse().setBody("""{"steps":[{"title":"$liveBody"}],"streak_days":1}""")
                    }
            }
        server.start()
    }

    private fun repository(context: Context): Repository {
        val repo = Repository(context)
        fun set(name: String, value: Any) {
            Repository::class.java.getDeclaredField(name).apply { isAccessible = true; set(repo, value) }
        }
        set("wire", Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java))
        set("owner", "synthetic-wake")
        // signedIn is its own flag now, set by restore(); a session field on its own no longer means
        // signed in, so these tests were running as a signed-out learner and the saved-copy fallback
        // was never reached. This is the setup they always meant.
        set("signedIn", true)
        set(
            "session",
            obj("access_token" to "not-a-live-token", "expires_local" to (System.currentTimeMillis() + 3_600_000)),
        )
        repo.coldStartClock = { now }
        repo.coldStartPause = { ms -> now += ms }
        return repo
    }

    /** The retry loop hands notes over on the main thread; Robolectric needs it idled. */
    private fun pump() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

    /** The fresh copy is handed over on the main thread, so the looper must be pumped, not blocked. */
    private suspend fun awaitFresh(fresh: CompletableDeferred<String>): String {
        withTimeout(5_000) { while (!fresh.isCompleted) { pump(); delay(5) } }
        return fresh.getCompleted()
    }

    private fun freshContext(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("learning.db")
        return context
    }

    @After
    fun tearDown() {
        if (::server.isInitialized) server.shutdown()
    }

    @Test
    fun aThirtySecondBootKeepsTheSavedCopyAndThenSwapsInTheFreshCopy() = runBlocking {
        startServer()
        try {
            val repo = repository(freshContext())
            now = 0
            bootMs = 0
            liveBody = "Saved plan"
            val seed = repo.cacheGetWaking("today", {}) {}
            assertFalse("a live first read is not stale", seed.second)
            assertTrue(seed.first.contains("Saved plan"))

            // The next open is a cold one: the server answers nothing for 30 s of simulated time.
            now = 0
            bootMs = 30_000
            liveBody = "Fresh plan"
            val fresh = CompletableDeferred<String>()
            val notes = mutableListOf<String>()
            val painted = repo.cacheGetWaking("today", { notes.add(it) }, { fresh.complete(it) })

            assertTrue("the saved copy must be painted, not a failure", painted.second)
            assertTrue("the painted copy is the saved one", painted.first.contains("Saved plan"))
            withTimeout(3_000) { while (!notes.any { it.contains("السيرفر") }) { pump(); delay(5) } }

            val landed = awaitFresh(fresh)
            assertTrue("the fresh copy must replace the saved one", landed.contains("Fresh plan"))
            assertTrue("the retry must survive the whole boot, reached ${now}ms", now >= 30_000)
            repeat(5) { pump(); Thread.sleep(10) }
            assertEquals("the waking note is cleared when the fresh copy lands", "", notes.last())
            println("DEBUG cold boot now=${now}ms requests=${server.requestCount} notes=$notes")
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun whenTheBudgetRunsOutTheSavedCopyStaysAndNothingIsRaised() = runBlocking {
        startServer()
        try {
            val repo = repository(freshContext())
            now = 0
            bootMs = 0
            liveBody = "Saved plan"
            repo.cacheGetWaking("today", {}) {}

            now = 0
            bootMs = 400_000 // never wakes inside the budget
            val fresh = CompletableDeferred<String>()
            val notes = mutableListOf<String>()
            val painted = repo.cacheGetWaking("today", { notes.add(it) }, { fresh.complete(it) })
            assertTrue(painted.second)
            assertTrue(painted.first.contains("Saved plan"))

            withTimeout(5_000) { while (now < 40_000) { pump(); delay(5) } }
            delay(200)
            repeat(5) { pump(); Thread.sleep(10) }
            assertFalse("nothing may replace the saved copy", fresh.isCompleted)
            assertTrue("the loop must stop at the budget, reached ${now}ms", now >= 40_000)
            assertEquals("the waking note is cleared when the app gives up", "", notes.last())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun withNoSavedCopyTheFailureOnlySurfacesAfterTheWholeBudget() = runBlocking {
        startServer()
        try {
            val repo = repository(freshContext())
            now = 0
            bootMs = 400_000
            val notes = mutableListOf<String>()
            var failure: Exception? = null
            try {
                repo.cacheGetWaking("today", { notes.add(it) }) {}
            } catch (e: Exception) {
                failure = e
            }
            assertNotNull("a first run with no server must still report the failure", failure)
            pump()
            assertTrue("the failure waits for the budget, reached ${now}ms", now >= 40_000)
            assertTrue("the waking note is shown while it tries", notes.any { it.contains("السيرفر") })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun theSameWindowCoversTheRoadmapPlanAndDueCards() = runBlocking {
        startServer()
        try {
            val repo = repository(freshContext())
            listOf("plan/current", "vocab/due").forEach { path ->
                now = 0
                bootMs = 0
                liveBody = "Saved $path"
                repo.cacheGetWaking(path, {}) {}
                now = 0
                bootMs = 30_000
                liveBody = "Fresh $path"
                val fresh = CompletableDeferred<String>()
                val painted = repo.cacheGetWaking(path, {}, { fresh.complete(it) })
                assertTrue("$path must paint its saved copy", painted.second)
                assertTrue("$path painted the saved copy", painted.first.contains("Saved $path"))
                assertTrue("$path must refresh behind the screen", awaitFresh(fresh).contains("Fresh $path"))
                repeat(3) { pump(); Thread.sleep(10) }
            }
        } finally {
            server.shutdown()
        }
    }
}
