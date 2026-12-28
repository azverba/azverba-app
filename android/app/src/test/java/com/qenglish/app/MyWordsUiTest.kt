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
 * Renders My own words: the privacy line on screen, a pasted work line, the phone reading, the
 * history kept locally, and the Arabic layout. The AI answers 503, which is the fallback path.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MyWordsUiTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-mywords/$name.png")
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
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-mywords-learner")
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

    private fun openPractice(ar: Boolean = false) {
        openMoreForToday(compose)
        compose.onNodeWithText(if (ar) "تدرّب" else "Practice").performClick()
        compose.waitForIdle()
        val label = if (ar) "كلماتي من شغلي" else "My own words"
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(label).performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mywords-privacy").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
    }

    @Test fun thePrivacyLineIsOnTheScreenAndThePhoneReadsHisLine() {
        mount(false)
        openPractice()
        compose.onNodeWithTag("mywords-privacy").assertIsDisplayed()
        shot("mywords-open")
        compose.onNodeWithTag("mywords-field").performScrollTo().performTextInput(
            "You didn't send the report again and the quality is unacceptable, we found 3 defects in the lot and you must improve.",
        )
        compose.waitForIdle()
        compose.onNodeWithTag("mywords-check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mywords-phone").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("mywords-phone").performScrollTo()
        compose.waitForIdle()
        shot("mywords-phone-reading")
        // The AI is asleep in this test, so the fallback line has to stand on its own.
        compose.onNodeWithTag("mywords-ai-failed").performScrollTo()
        compose.waitForIdle()
        shot("mywords-ai-failed")
        // The draft stayed on the phone.
        val draft = runBlocking { repo.draft("mywords/draft") }
        assertTrue(draft.contains("unacceptable"))
    }

    @Test fun theHistoryStaysLocalAndCanBeCleared() {
        mount(false)
        openPractice()
        runBlocking {
            repo.draft(
                MyWordsStore.PATH,
                MyWordsStore.encode(listOf(MyWordsEntry("w1", 1L, "we find 3 defects in lot 12", "we found 3 defects in lot 12", "", emptyList()))),
            )
        }
        // Re-open so the screen reads the history it now has.
        compose.onNodeWithText("Back to Practice").performScrollTo().performClick()
        compose.waitForIdle()
        openPractice()
        compose.onNodeWithTag("mywords-history").performScrollTo().assertExists()
        shot("mywords-history")
        compose.onNodeWithTag("mywords-clear").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Clear").performClick()
        compose.waitForIdle()
        val stored = MyWordsStore.parse(runBlocking { repo.draft(MyWordsStore.PATH) })
        assertEquals(0, stored.size)
    }

    @Test fun myOwnWordsInArabic() {
        mount(true)
        openPractice(ar = true)
        compose.onNodeWithTag("mywords-privacy").assertIsDisplayed()
        shot("mywords-ar")
    }
}
