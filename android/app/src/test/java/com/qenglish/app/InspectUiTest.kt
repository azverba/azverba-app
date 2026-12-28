package com.qenglish.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * Renders the Inspect section as he meets it: the section opening from Today, the list of lots,
 * one lot decided, one lot decided wrongly, the NCR line read back, and the Arabic layout.
 * The server answers every AI call with 503, so the screens are exercised exactly as they run
 * when the free AI is asleep.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InspectUiTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-inspect/$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { im.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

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
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-inspection-learner")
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

    private fun openInspect() {
        openMoreForToday(compose)
        compose.onNodeWithText("Inspect").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("inspect-progress").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
    }

    private fun openLot(id: String) {
        openMoreForToday(compose)
        compose.onNodeWithTag("inspect-open-$id").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("inspect-part").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
    }

    @Test fun theSectionOpensFromTodayAndListsEveryLot() {
        mount(false)
        shot("today-index")
        openInspect()
        compose.onNodeWithTag("inspect-progress").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("inspect-open-mbc-scratch").fetchSemanticsNodes().isNotEmpty())
        shot("inspect-list")
        compose.onNodeWithTag("inspect-open-connector-pushback").performScrollTo()
        compose.waitForIdle()
        shot("inspect-list-end")
    }

    @Test fun aRightDecisionOnTheStandardIsConfirmed() {
        mount(false)
        openInspect()
        openLot("mbc-scratch")
        compose.onNodeWithTag("inspect-observed").assertExists()
        shot("inspect-lot-open")

        compose.onNodeWithTag("inspect-decision-reject").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-defect-scratch").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-ncr-field").performScrollTo()
            .performTextInput(
                "During incoming inspection of lot LN-2412 (1,000 painted metal back covers, sample 80, AQL 0.65 level II), 3 covers showed a 12-15 mm scratch on the A-surface that catches a fingernail. WI-QA-01 item 7 allows no scratch longer than 5 mm, so these are major defects. The lot is rejected and held for your containment and replacement plan.",
            )
        compose.waitForIdle()
        shot("inspect-lot-filled")
        compose.onNodeWithTag("inspect-check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("inspect-verdict").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("inspect-verdict-title").assertTextEquals("Right on both")
        compose.onNodeWithTag("inspect-ncr-check").performScrollTo()
        compose.waitForIdle()
        shot("inspect-verdict-right")
        // The AI is asleep in this test, so the phone check has to carry the screen.
        compose.onNodeWithTag("inspect-ai-failed").performScrollTo()
        compose.waitForIdle()
        shot("inspect-verdict-ai-failed")
        // It was kept on the phone, not only drawn.
        val stored = InspectStore.parse(runBlocking { repo.draft(InspectStore.PATH) })
        assertEquals(1, InspectStore.inspected(stored))
        assertEquals(1, InspectStore.correct(stored))
    }

    @Test fun aDecisionAgainstTheStandardIsCorrectedWithTheReason() {
        mount(false)
        openInspect()
        openLot("mbc-thickness")
        compose.onNodeWithTag("inspect-decision-accept").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-defect-thickness").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-ncr-field").performScrollTo()
            .performTextInput("Lot LN-2431 has 600 covers and the paint is 18 microns, the requirement is 25 to 35 microns, so I reject it.")
        compose.waitForIdle()
        compose.onNodeWithTag("inspect-check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("inspect-verdict").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("inspect-verdict-title").assertTextEquals("Not yet")
        val decisionLine =
            compose.onNodeWithTag("inspect-verdict-decision").fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString(" ") { it.text }
        assertTrue(decisionLine, decisionLine.contains("Reject"))
        compose.onNodeWithTag("inspect-verdict").performScrollTo()
        compose.waitForIdle()
        shot("inspect-verdict-wrong-decision")
        val stored = InspectStore.parse(runBlocking { repo.draft(InspectStore.PATH) })
        assertEquals(0, InspectStore.correct(stored))
        assertEquals(1, InspectStore.inspected(stored))
    }

    @Test fun aHoldLotIsExplainedNotScoredAsAReject() {
        mount(false)
        openInspect()
        openLot("pcba-coc")
        compose.onNodeWithTag("inspect-decision-hold").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-defect-no-coc").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-ncr-field").performScrollTo()
            .performTextInput("Lot PCB-1201 (2,000 boards, sample 125) passed the visual check, but it arrived without the certificate of conformity. The lot is on hold until the documents arrive.")
        compose.waitForIdle()
        compose.onNodeWithTag("inspect-check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("inspect-verdict").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("inspect-verdict-title").assertTextEquals("Right on both")
        compose.onNodeWithTag("inspect-verdict-title").performScrollTo()
        compose.waitForIdle()
        shot("inspect-verdict-hold")
    }

    @Test fun theSectionInArabic() {
        mount(true)
        openInspect()
        shot("inspect-list-ar")
        openLot("plastic-flash")
        shot("inspect-lot-ar")
    }
}
