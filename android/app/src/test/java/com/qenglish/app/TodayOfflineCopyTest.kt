package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * Today's offline sentence stands on a refresh that really failed, not on one still running.
 *
 * The saved copy is painted first on every open and the refresh runs behind it, so the flag the
 * screen used to read was true on the healthy path too. Four seconds later it printed "You are
 * offline" over a working connection while the free server was still waking, which takes far
 * longer than four seconds. These two runs hold the line from both sides: while the server is
 * waking there is no offline sentence, however long that takes, and when the cold-start budget
 * is spent with no answer the sentence appears.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayOfflineCopyTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val fixtures: JSONObject by lazy {
        JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
    }
    private val server = MockWebServer()

    // "up" answers from the fixtures, "waking" refuses until wakeAt and then answers, "down"
    // never answers. The saved copies are seeded while the server is up, as a previous open
    // would have left them.
    @Volatile private var mode = "up"
    @Volatile private var wakeAt = 0L
    private lateinit var repo: Repository
    private lateinit var model: AppModel

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                val path = r.requestUrl!!.encodedPath
                if (r.method == "GET" && (mode == "down" || (mode == "waking" && System.currentTimeMillis() < wakeAt)))
                    return MockResponse().setResponseCode(503)
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"detail\":\"Synthetic waking server\"}")
                val value = fixtures.getJSONObject(if (r.method == "GET") "get" else "post")
                    .optJSONObject(path)
                return if (value != null)
                    MockResponse().setResponseCode(value.getInt("status"))
                        .setHeader("Content-Type", "application/json").setBody(value.get("body").toString())
                else MockResponse().setResponseCode(503)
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
        set("wire", wire); set("auth", wire); set("owner", "synthetic-today-offline")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token")
            .put("expires_local", System.currentTimeMillis() + 3_600_000))
        model = AppModel(repo)
        compose.waitUntil(5_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            model.state.value.ready
        }
        set("signedIn", true)
        repeat(10) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        set("signedIn", true)
        // The copies a previous open saved, written through the app's own read.
        runBlocking {
            listOf("analytics", "today", "recommendations").forEach { repo.cacheGetWaking(it, {}) {} }
        }
    }

    @After fun stop() {
        server.shutdown()
        ApplicationProvider.getApplicationContext<android.content.Context>().deleteDatabase("learning.db")
    }

    private fun showToday() {
        compose.setContent {
            val base by model.state.collectAsState()
            val s = base.copy(arabic = false, signedIn = true)
            QEnglishTheme(dark = false, arabic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                        WorkHome(model, s) { _, _ -> }
                    }
                }
            }
        }
        compose.waitUntil(15_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("one-thing-start").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun offlineSentences(): Int =
        compose.onAllNodesWithText("You are offline", substring = true).fetchSemanticsNodes().size

    private fun failureSentences(): Int =
        compose.onAllNodesWithText("could not be updated just now", substring = true)
            .fetchSemanticsNodes().size

    @Test fun whileTheServerWakesTodayDoesNotCallTheLearnerOffline() {
        // The server refuses for the first seconds of this open, well past the four seconds the
        // old screen waited before printing the sentence, then answers inside the budget.
        mode = "waking"
        wakeAt = System.currentTimeMillis() + 5_500
        repo.networkAvailable = { true }
        showToday()
        // Drive the compose clock past the old screen's four-second timer while the refresh is
        // still waking in real time. On the old code this is exactly when the offline sentence
        // appeared, so this assertion fails there and passes only with no timer.
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(5_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(
            "no offline sentence after the old four-second timer, while still waking",
            0, offlineSentences(),
        )
        val deadline = System.currentTimeMillis() + 20_000
        var sawWakingNote = false
        while (System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(
                "no offline sentence while the refresh is still waking the server",
                0, offlineSentences(),
            )
            if (model.state.value.note.isNotEmpty()) sawWakingNote = true
            // The fresh copy landed and cleared the waking note: the refresh is over.
            if (sawWakingNote && model.state.value.note.isEmpty() &&
                System.currentTimeMillis() > wakeAt) break
            Thread.sleep(200)
        }
        assertTrue("the waking note must have shown, so the refresh really ran", sawWakingNote)
        assertTrue("the server must have woken inside the budget", System.currentTimeMillis() > wakeAt)
        repeat(5) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        assertEquals("and none after the fresh copy lands either", 0, offlineSentences())
    }

    @Test fun whenTheRefreshReallyFailsOnlineTheFailureSentenceAppearsNotOffline() {
        // The budget is spent with no answer while the device is online: the server failed,
        // the learner is not offline, and the sentence must say so.
        repo.coldStartBudgetMs = 900L
        repo.coldStartAttemptMs = 300L
        repo.coldStartPause = { delay(50) }
        repo.networkAvailable = { true }
        mode = "down"
        showToday()
        compose.waitUntil(15_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            failureSentences() == 1
        }
        assertEquals(1, failureSentences())
        assertEquals(0, offlineSentences())
    }

    @Test fun whenTheRefreshReallyFailsOfflineTheOfflineSentenceAppears() {
        // Same spent budget, but the device itself has no network: now "offline" is the truth.
        repo.coldStartBudgetMs = 900L
        repo.coldStartAttemptMs = 300L
        repo.coldStartPause = { delay(50) }
        repo.networkAvailable = { false }
        mode = "down"
        showToday()
        compose.waitUntil(15_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            offlineSentences() == 1
        }
        assertEquals(1, offlineSentences())
        assertEquals(0, failureSentences())
    }
}
