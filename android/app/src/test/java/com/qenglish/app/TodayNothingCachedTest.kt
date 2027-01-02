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
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * The first open with nothing saved, on both sides of the same line.
 *
 * With no saved copy, cacheGetWaking has nothing to paint: it keeps trying for the cold-start
 * budget and only then throws. The screen swallowed that for the figures, so a learner with
 * nothing cached saw an empty count and no word about it, while the only sentences on the screen
 * pointed at a last update that had never happened. Now the figures say they could not be loaded -
 * and a first open whose server answers inside the budget says nothing at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayNothingCachedTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val fixtures: JSONObject by lazy {
        JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
    }
    private val server = MockWebServer()

    /** The simulated cold-start clock, so the 40 s budget costs no real time. */
    private var now = 0L

    /** "down" never answers; "slow" starts answering once [bootAt] is reached. */
    @Volatile private var mode = "down"
    @Volatile private var bootAt = 0L
    private lateinit var repo: Repository
    private lateinit var model: AppModel

    private fun idle() =
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

    @Before fun start() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    val path = r.requestUrl!!.encodedPath
                    val answering = mode == "slow" && now >= bootAt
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
        set("wire", wire); set("auth", wire); set("owner", "synthetic-today-nothing")
        set(
            "session",
            JSONObject().put("access_token", "synthetic-not-a-live-token")
                .put("expires_local", System.currentTimeMillis() + 3_600_000),
        )
        model = AppModel(repo)
        compose.awaitCondition(5_000) {
            idle()
            model.state.value.ready
        }
        set("signedIn", true)
        repeat(10) { idle() }
        set("signedIn", true)
        // Nothing is seeded on purpose: this is the first open on a phone that has never had an
        // answer, which is the state this test exists for.
        repo.coldStartClock = { now }
        repo.coldStartPause = { ms -> now += ms }
        repo.coldStartAttemptMs = 300L
        repo.networkAvailable = { true }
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
        compose.awaitCondition(15_000) {
            idle()
            compose.onAllNodesWithTag("one-thing-start").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun count(text: String): Int =
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    @Test fun withNothingCachedAFailedFetchSaysSo() {
        mode = "down"
        showToday()
        // Nothing was ever saved, the budget is spent and the server never answers: the figures
        // area has to say so. Before this fix it said nothing at all, so this wait is what fails.
        compose.awaitCondition(20_000) {
            idle()
            count("could not be loaded just now") == 1
        }
        assertEquals(1, count("could not be loaded just now"))
        // There is no earlier update to point at, so the saved-copy sentence must not be printed.
        assertEquals("no last update exists to describe", 0, count("from your last update"))
        // The device has a network; the server is what failed.
        assertEquals("the learner is not offline", 0, count("You are offline"))
    }

    @Test fun aFirstOpenWhoseServerAnswersInsideTheBudgetSaysNothingAboutFailing() {
        // The server is asleep for the first 20 s of simulated time and answers inside the 40 s
        // budget. That is a slow start, not a failure, and the screen must not report one.
        mode = "slow"
        bootAt = 20_000
        showToday()
        // The count line only exists once the account's own analytics are on screen.
        compose.awaitCondition(20_000) {
            idle()
            compose.onAllNodesWithTag("one-thing-count").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, count("could not be loaded just now"))
        assertEquals(0, count("from your last update"))
        assertEquals(0, count("You are offline"))
    }
}
