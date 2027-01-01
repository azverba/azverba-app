package com.qenglish.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/** Renders the rebuilt Today screen for a visual check. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayShotTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-today/$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { im.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @After fun tearDown() { if (::server.isInitialized) server.shutdown() }

    /**
     * Waits for the app to send this request, then returns it.
     *
     * This blocks on the server's own queue with a deadline instead of spinning the main looper in
     * a loop: the answer to the request is delivered from MockWebServer on another thread and
     * resumed on the main looper, and a hot loop on the test thread starves that delivery on a
     * loaded runner. Requests the screen sent earlier are drained and ignored.
     */
    private fun awaitRequest(path: String, millis: Long = 20_000): RecordedRequest? {
        val deadline = System.currentTimeMillis() + millis
        while (true) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) return null
            val r = server.takeRequest(left, TimeUnit.MILLISECONDS) ?: return null
            if (r.requestUrl?.encodedPath == path) return r
        }
    }

    private fun mount(ar: Boolean) {
        context.getSharedPreferences("qenglish-welcome", Context.MODE_PRIVATE).edit().clear().commit()
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.requestUrl!!.encodedPath == "/writing/evaluate")
                    return MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                        .setBody(
                            """{"submission":{"id":"s1"},"feedback":{"corrected_text":"I use the sampling plan, ISO 2859-1. The lot size sets the sample, critical and major have separate AQLs, and the lot stays on hold until the result is recorded in the NCR.","errors":[{"original":"I use sampling plan","corrected":"I use the sampling plan","rule_en":"A singular countable noun needs an article.","category":"articles","type":"grammar","severity":2},{"original":"The lot size set the sample","corrected":"The lot size sets the sample","rule_en":"Third person singular takes -s in the present simple.","category":"tense","type":"grammar","severity":2}]}}"""
                        )
                val x = f.getJSONObject("get").optJSONObject(request.requestUrl!!.encodedPath)
                return if (x == null) MockResponse().setResponseCode(503)
                else MockResponse().setResponseCode(x.getInt("status")).setHeader("Content-Type", "application/json").setBody(x.get("body").toString())
            }
        }
        server.start()
        val r = Repository(context).also { runBlocking { it.saveSetting("language", if (ar) "ar" else "en") } }
        val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
        fun set(k: String, v: Any) { Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(r, v) }
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-visual-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token").put("expires_local", System.currentTimeMillis() + 3_600_000))
        WelcomePrefs.finish(context)
        val m = AppModel(r)
        compose.setContent { QEnglish(m) }
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            m.state.value.ready && !m.state.value.busy
        }
        // restore() ran on the model's own coroutine and left the learner signed out; sign in on
        // the repo and in the state the screens read, so Today shows the account panels.
        set("owner", "synthetic-root-visual-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token").put("expires_local", System.currentTimeMillis() + 3_600_000))
        set("signedIn", true)
        AppModel::class.java.getDeclaredField("mutable").apply { isAccessible = true }
            .get(m).let { (it as kotlinx.coroutines.flow.MutableStateFlow<AppState>).value = it.value.copy(signedIn = true) }
        throughLaunchHold(compose)
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("today-decision").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(10) { Thread.sleep(60); compose.waitForIdle() }
    }

    @Test fun todayEnglish() {
        mount(false)
        compose.onNodeWithTag("one-thing-title").assertExists().assertIsDisplayed()
        compose.onNodeWithTag("week-strip").assertExists()
        shot("today-en")
        compose.onNodeWithTag("page-scroll").performTouchInput { swipeUp() }
        compose.waitForIdle()
        shot("today-en-scrolled")
    }

    @Test fun interviewScreen() {
        mount(false)
        compose.onNodeWithText("Practice").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Interview answers").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("How do you decide how many units to inspect when a lot arrives?").performScrollTo().assertExists()
        shot("interview-list")
        compose.onNodeWithTag("answer-iqc-sample").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("field-iqc-sample").performTextInput("I use the sampling plan, ISO 2859-1. The lot size sets the sample, critical and major have separate AQLs, and the lot stays on hold until the result is recorded in the NCR.")
        compose.waitForIdle()
        compose.onNodeWithText("Check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("check-iqc-sample").assertExists()
        shot("interview-check")
    }

    @Test fun interviewAiCorrection() {
        mount(false)
        compose.onNodeWithText("Practice").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Interview answers").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("answer-iqc-sample").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("field-iqc-sample").performTextInput("I use sampling plan, ISO 2859-1. The lot size set the sample, critical and major have separate AQLs, and the lot stays on hold until the result is recorded in the NCR.")
        compose.waitForIdle()
        compose.onNodeWithText("Check").performScrollTo().performClick()
        // Let the click's coroutine start and hand its call to the HTTP client before the test
        // thread parks on the server's queue below: from that point the call is on OkHttp's own
        // thread and the main looper is no longer needed to send it.
        compose.waitForIdle()
        // The correction is a request, so the test waits for the request itself. If Check never
        // asks the server this fails here and says so, instead of surfacing twenty seconds later
        // as "the node never appeared".
        val posted = awaitRequest("/writing/evaluate")
        assertNotNull("Check must ask the server for the correction", posted)
        assertTrue(
            "the correction is asked for the answer that was typed",
            posted!!.body.readUtf8().contains("interview_answer"),
        )
        // The answer comes back on the main looper, which the compose rule pumps; waiting on the
        // node needs no manual idle loop.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("ai-fix").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithTag("ai-failed").fetchSemanticsNodes().isNotEmpty()
        }
        // A timeout used to be the only way this test could report a screen that said the
        // correction was unavailable; now that is its own failure with its own message.
        assertEquals(
            "the correction must be shown, not reported unavailable",
            0,
            compose.onAllNodesWithTag("ai-failed").fetchSemanticsNodes().size,
        )
        compose.onNodeWithTag("ai-fix").assertExists()
        compose.onAllNodesWithText("What to fix in the English", substring = true).assertCountEquals(1)
        assertTrue(
            "the corrected sentence the mock returned must be on screen",
            compose.onAllNodesWithText("The lot size sets the sample", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        compose.onNodeWithTag("page-scroll").performTouchInput { swipeUp() }
        compose.waitForIdle()
        shot("interview-ai")
    }

    @Test fun todayArabic() {
        mount(true)
        compose.onNodeWithTag("one-thing-title").assertExists()
        shot("today-ar")
    }
}
