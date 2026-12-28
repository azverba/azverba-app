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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * Renders the Report section as he meets it: the months, one month decided on the raw count
 * (wrong), one written properly, the ranking and the count note, and the Arabic layout.
 * The server answers every AI call with 503, so the phone checks are what the screens show.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MonthlyReportUiTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-report/$name.png")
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
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-report-learner")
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

    private fun openReport() {
        openMoreForToday(compose)
        compose.onNodeWithText("Report").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("month-progress").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
    }

    private fun openMonth(id: String) {
        openMoreForToday(compose)
        compose.onNodeWithTag("month-open-$id").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("month-title").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
    }

    private fun waitVerdict() {
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("month-verdict").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(4) { Thread.sleep(60); compose.waitForIdle() }
    }

    @Test fun theSectionOpensFromTodayAndListsTheMonths() {
        mount(false)
        openReport()
        compose.onNodeWithTag("month-progress").assertIsDisplayed()
        shot("report-list")
        compose.onNodeWithTag("month-open-2026-06").performScrollTo()
        compose.waitForIdle()
        shot("report-list-end")
    }

    @Test fun rankingByTheRawCountIsCaught() {
        mount(false)
        openReport()
        openMonth("2026-03")
        shot("report-month-open")
        // EPG has the most defects (96) but not the worst rate: the mistake this trains out.
        compose.onNodeWithTag("month-supplier-epg-in-house").performScrollTo().performClick()
        compose.onNodeWithTag("month-material-mainboard").performScrollTo().performClick()
        compose.onNodeWithTag("month-defect-solder-bridge").performScrollTo().performClick()
        compose.onNodeWithTag("month-action-field").performScrollTo()
            .performTextInput("Hold the next EPG lot for a 100% sort and ask for a corrective action by 15 April.")
        compose.onNodeWithTag("month-summary-field").performScrollTo()
            .performTextInput("EPG had the most defects in March with 96 in 4,800 boards. We will hold the next lot for a full sort and ask for a corrective action by 15 April.")
        compose.waitForIdle()
        compose.onNodeWithTag("month-check").performScrollTo().performClick()
        waitVerdict()
        compose.onNodeWithTag("month-verdict-title").assertTextEquals("Not yet")
        compose.onNodeWithTag("month-count-note").performScrollTo()
        compose.waitForIdle()
        shot("report-verdict-wrong")
        val stored = MonthStore.parse(runBlocking { repo.draft(MonthStore.PATH) })
        assertEquals(1, MonthStore.written(stored))
        assertEquals(0, MonthStore.correct(stored))
    }

    @Test fun theWorstRateIsConfirmedWithTheRanking() {
        mount(false)
        openReport()
        openMonth("2026-04")
        compose.onNodeWithTag("month-supplier-al-nour").performScrollTo().performClick()
        compose.onNodeWithTag("month-material-painted-metal-back-cover").performScrollTo().performClick()
        compose.onNodeWithTag("month-defect-paint-run").performScrollTo().performClick()
        compose.onNodeWithTag("month-action-field").performScrollTo()
            .performTextInput("Ask Al-Nour for the paint-line parameters and re-measure the next lot before release.")
        compose.onNodeWithTag("month-summary-field").performScrollTo()
            .performTextInput(
                "Al-Nour had the worst rate in April at 3.00% on painted metal back covers, with 27 defects in 900 pieces, mostly paint runs. " +
                    "EPG had more defects in total but a lower rate, so the rate decides the priority. " +
                    "We will ask Al-Nour for the paint-line parameters and re-measure the next lot before release.",
            )
        compose.waitForIdle()
        shot("report-month-filled")
        compose.onNodeWithTag("month-check").performScrollTo().performClick()
        waitVerdict()
        compose.onNodeWithTag("month-verdict-title").assertTextEquals("Right on the numbers")
        compose.onNodeWithTag("month-ranking").performScrollTo()
        compose.waitForIdle()
        shot("report-verdict-right")
        compose.onNodeWithTag("month-summary-check").performScrollTo()
        compose.waitForIdle()
        shot("report-summary-check")
        val stored = MonthStore.parse(runBlocking { repo.draft(MonthStore.PATH) })
        assertEquals(1, MonthStore.correct(stored))
    }

    @Test fun theSectionInArabic() {
        mount(true)
        openReport()
        shot("report-list-ar")
        openMonth("2026-05")
        shot("report-month-ar")
    }
}
