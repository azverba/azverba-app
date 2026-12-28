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
 * Renders Decide and Supplier: the sampling decision on the ladder, the row caught when it is
 * wrong, the supplier ask checked for its five parts, and both in Arabic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewSectionsUiTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-sections/$name.png")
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
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-sections-learner")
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

    private fun openSection(title: String, readyTag: String) {
        openMoreForToday(compose)
        compose.onNodeWithText(title).performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag(readyTag).fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
    }

    @Test fun theSamplingLadderConfirmsARightPlan() {
        mount(false)
        openSection("Decide", "decide-progress")
        shot("decide-list")
        compose.onNodeWithTag("decide-open-mbc-1000").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("decide-part").fetchSemanticsNodes().isNotEmpty()
        }
        shot("decide-lot-open")
        compose.onNodeWithTag("decide-sample-80").performScrollTo().performClick()
        compose.onNodeWithTag("decide-acre-1-2").performScrollTo().performClick()
        compose.onNodeWithTag("decide-reject").performScrollTo().performClick()
        compose.onNodeWithTag("decide-check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("decide-verdict").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("decide-verdict-title").assertTextEquals("Right on the plan and the decision")
        compose.onNodeWithTag("decide-explanation").performScrollTo()
        compose.waitForIdle()
        shot("decide-verdict-right")
        val stored = DecideStore.parse(runBlocking { repo.draft(DecideStore.PATH) })
        assertEquals(1, DecideStore.correct(stored))
    }

    @Test fun theWrongRowIsExplained() {
        mount(false)
        openSection("Decide", "decide-progress")
        compose.onNodeWithTag("decide-open-pcba-600").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("decide-part").fetchSemanticsNodes().isNotEmpty()
        }
        // 600 pieces is code J (sample 80, 1/2); picking 125 is the K row.
        compose.onNodeWithTag("decide-sample-125").performScrollTo().performClick()
        compose.onNodeWithTag("decide-acre-2-3").performScrollTo().performClick()
        compose.onNodeWithTag("decide-accept").performScrollTo().performClick()
        compose.onNodeWithTag("decide-check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("decide-verdict").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("decide-verdict-title").assertTextEquals("Not yet")
        compose.onNodeWithTag("decide-verdict-sample").assertExists()
        compose.onNodeWithTag("decide-explanation").performScrollTo()
        compose.waitForIdle()
        shot("decide-verdict-wrong")
    }

    @Test fun theSupplierAskIsChecked() {
        mount(false)
        openSection("Supplier", "supplier-progress")
        shot("supplier-list")
        compose.onNodeWithTag("supplier-open-alnour-03").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("supplier-title").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("supplier-field").performScrollTo().performTextInput(
            "Dear Al-Nour, in March we inspected 1,200 pieces from four lots and found 30 defects, a rate of 2.50%, mostly paint scratches. " +
                "Please contain the lots you already shipped and hold further shipments until we agree the sort. " +
                "Send the root cause with the evidence, the corrective action on the paint line, and how you will verify it over the next two lots. " +
                "Give us a date for each answer.",
        )
        compose.waitForIdle()
        shot("supplier-month-filled")
        compose.onNodeWithTag("supplier-check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("supplier-verdict").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("supplier-verdict-title").assertTextEquals("All five asks, and the rate is right")
        compose.onNodeWithTag("supplier-verdict-title").performScrollTo()
        compose.waitForIdle()
        shot("supplier-verdict")
        val stored = SupplierStore.parse(runBlocking { repo.draft(SupplierStore.PATH) })
        assertEquals(1, SupplierStore.concrete(stored))
    }

    @Test fun decideInArabic() {
        mount(true)
        openSection("Decide", "decide-progress")
        shot("decide-list-ar")
        compose.onNodeWithTag("decide-open-frame-250").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("decide-part").fetchSemanticsNodes().isNotEmpty()
        }
        shot("decide-lot-ar")
    }

    @Test fun supplierInArabic() {
        mount(true)
        openSection("Supplier", "supplier-progress")
        shot("supplier-list-ar")
        compose.onNodeWithTag("supplier-open-delta-05").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("supplier-title").fetchSemanticsNodes().isNotEmpty()
        }
        shot("supplier-month-ar")
    }
}
