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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/** Renders Reference: the sheet list, a search, the AQL table open, and the Arabic layout. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReferenceUiTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-reference/$name.png")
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
        val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
        fun set(k: String, v: Any) { Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(r, v) }
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-reference-learner")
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

    private fun openReference() {
        openMoreForToday(compose)
        compose.onNodeWithText("Reference").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("ref-search").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
    }

    @Test fun theSheetsOpenAndTheAqlTableReadsAtAGlance() {
        mount(false)
        openReference()
        shot("reference-list")
        compose.onNodeWithTag("ref-sheet-aql").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("ref-sheet-aql").performScrollTo()
        compose.waitForIdle()
        shot("reference-aql-open")
    }

    @Test fun searchNarrowsToTheSheetHeNeeds() {
        mount(false)
        openReference()
        compose.onNodeWithTag("ref-search").performTextInput("bridge")
        compose.waitForIdle()
        compose.onNodeWithTag("ref-sheet-defect-words").performScrollTo().assertExists()
        shot("reference-search")
        compose.onNodeWithTag("ref-search").performTextClearance()
        compose.onNodeWithTag("ref-search").performTextInput("zzzz")
        compose.waitForIdle()
        compose.onNodeWithTag("ref-empty").performScrollTo().assertExists()
        shot("reference-empty")
    }

    @Test fun theCategoryChipFilters() {
        mount(false)
        openReference()
        compose.onNodeWithTag("ref-cat-8d").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("ref-sheet-eight-d").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("ref-sheet-eight-d").performScrollTo()
        compose.waitForIdle()
        shot("reference-8d-open")
    }

    @Test fun referenceInArabic() {
        mount(true)
        openReference()
        shot("reference-list-ar")
        compose.onNodeWithTag("ref-sheet-ncr-flow").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("ref-sheet-ncr-flow").performScrollTo()
        compose.waitForIdle()
        shot("reference-ncr-ar")
    }
}
