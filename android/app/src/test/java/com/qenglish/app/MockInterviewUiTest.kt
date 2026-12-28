package com.qenglish.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * Renders the mock interview: the role choice, a six question session with a follow-up that reacts
 * to the answer, the report card, the AI-down state on the report, and the Arabic layout. The AI
 * answers 503, which is the fallback path.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MockInterviewUiTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository

    private val answer =
        "In lot LN-2412 we found 3 covers with a 12 mm scratch against the 5 mm limit in WI-QA-01. " +
            "I put the lot on hold and wrote the NCR the same day. I owned the containment step: we sorted " +
            "840 pieces on the line and in the warehouse and I kept the photos as evidence. After the fixture " +
            "change the next three lots came in clean, so I closed the 8D."

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-mock/$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { im.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun text(tag: String): String =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }

    @After fun tearDown() { if (::server.isInitialized) server.shutdown() }

    private fun mount(ar: Boolean) {
        context.getSharedPreferences("qenglish-welcome", Context.MODE_PRIVATE).edit().clear().commit()
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.requestUrl!!.encodedPath == "/writing/evaluate") return MockResponse().setResponseCode(503)
                val x = f.getJSONObject("get").optJSONObject(request.requestUrl!!.encodedPath)
                return if (x == null) MockResponse().setResponseCode(503)
                else MockResponse().setResponseCode(x.getInt("status")).setHeader("Content-Type", "application/json").setBody(x.get("body").toString())
            }
        }
        server.start()
        val r = Repository(context).also { runBlocking { it.saveSetting("language", if (ar) "ar" else "en") } }
        repo = r
        val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
        fun set(k: String, v: Any) { Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(r, v) }
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-mock-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token").put("expires_local", System.currentTimeMillis() + 3_600_000))
        WelcomePrefs.finish(context)
        val m = AppModel(r)
        compose.setContent { QEnglish(m) }
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            m.state.value.ready && !m.state.value.busy
        }
        throughLaunchHold(compose)
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("today-decision").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(10) { Thread.sleep(60); compose.waitForIdle() }
    }

    private fun openMock(ar: Boolean = false) {
        openMoreForToday(compose)
        compose.onNodeWithText(if (ar) "تدرّب" else "Practice").performClick()
        compose.waitForIdle()
        val label = if (ar) "مقابلة تجريبية" else "Mock interview"
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(label).performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mock-role-iqc").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
    }

    @Test fun aSessionRunsSixQuestionsWithAFollowUpAndEndsInAReport() {
        mount(false)
        openMock()
        compose.onNodeWithTag("mock-role-iqc").performScrollTo()
        shot("mock-roles")
        compose.onNodeWithTag("mock-role-iqc").performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mock-answer").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { i ->
            compose.onNodeWithTag("mock-answer").performScrollTo().performTextInput(answer)
            compose.waitForIdle()
            if (i == 0) {
                assertTrue(text("mock-progress").contains("1 of 6"))
                shot("mock-question-1")
            }
            compose.onNodeWithTag("mock-next").performScrollTo().performClick()
            compose.waitForIdle()
            if (i == 0) {
                // The follow-up reacts to "8D" in the answer he just gave.
                assertTrue(text("mock-kind").contains("Follow-up"))
                assertTrue(text("mock-question").contains("step", ignoreCase = true))
                shot("mock-follow-up")
            }
        }
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mock-score").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
        shot("mock-report")
        assertTrue(text("mock-score").contains("out of 100"))
        compose.onNodeWithTag("mock-three").performScrollTo().assertExists()
        compose.onNodeWithTag("mock-saved").performScrollTo().assertExists()
        shot("mock-report-bottom")
        // The report is the only place that calls the AI, and it answers 503 here.
        compose.onNodeWithTag("mock-ai").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mock-ai-failed").fetchSemanticsNodes().isNotEmpty()
        }
        shot("mock-ai-failed")
        // Every answer is in his own bank on this phone.
        val banked = runBlocking { repo.draft("interview:open-iqc") }
        assertTrue(banked.contains("LN-2412"))
        val stored = MockStore.parse(runBlocking { repo.draft(MockStore.PATH) })
        assertTrue(stored.isNotEmpty())
        assertTrue(stored.first().turns.size == 6)
    }

    @Test fun theMockInterviewInArabic() {
        mount(true)
        openMock(ar = true)
        shot("mock-ar-roles")
        compose.onNodeWithTag("mock-role-iqc").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mock-answer").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
        shot("mock-ar-session")
    }
}
