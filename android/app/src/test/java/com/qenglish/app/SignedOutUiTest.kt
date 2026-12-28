package com.qenglish.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * A phone with no account at all: the app opens into the app, a practice section works, and the
 * only sign-in entry sits inside Settings. Screens are rendered in both languages.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SignedOutUiTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-signedout/$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { im.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @After fun tearDown() { if (::server.isInitialized) server.shutdown() }

    private fun mount(ar: Boolean) {
        runBlocking { context.store.edit { it.clear() } }
        context.getSharedPreferences("qenglish-welcome", Context.MODE_PRIVATE).edit().clear().commit()
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val x = f.getJSONObject("get").optJSONObject(request.requestUrl!!.encodedPath)
                return if (x == null) MockResponse().setResponseCode(503)
                else MockResponse().setResponseCode(x.getInt("status")).setHeader("Content-Type", "application/json").setBody(x.get("body").toString())
            }
        }
        server.start()
        val r = Repository(context)
        runBlocking { r.saveSetting("language", if (ar) "ar" else "en") }
        repo = r
        val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
        fun set(k: String, v: Any) { Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(r, v) }
        set("wire", wire); set("auth", wire)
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

    @Test fun theAppOpensWithNoAccountAndPracticeWorks() {
        mount(false)
        assertFalse(repo.signedIn)
        assertTrue(repo.owner.startsWith("local-"))
        // No sign-in screen anywhere on first open.
        assertTrue(compose.onAllNodesWithTag("login-portrait").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isEmpty())
        shot("signedout-today")
        // A practice section is fully usable.
        compose.onNodeWithText("Practice").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Mock interview").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mock-role-iqc").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("mock-role-iqc").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mock-answer").fetchSemanticsNodes().isNotEmpty()
        }
        // Work done signed out is kept on the phone.
        compose.onNodeWithTag("mock-answer").performScrollTo().performTextInput("I put the lot on hold and wrote the NCR.")
        compose.waitForIdle()
        compose.onNodeWithTag("mock-next").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(runBlocking { repo.draft("interview:open-iqc") }.contains("NCR"))
        // The only sign-in entry is inside Settings, and it does not block anything.
        compose.onNodeWithContentDescription("Account and settings").performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("settings-sign-in").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settings-sign-in").performScrollTo().assertIsDisplayed()
        shot("signedout-settings")
    }

    @Test fun theSignedOutAppInArabic() {
        mount(true)
        shot("signedout-ar-today")
        compose.onNodeWithText("تدرّب").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("حسابك والإعدادات").performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("settings-sign-in").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settings-sign-in").performScrollTo()
        compose.waitForIdle()
        shot("signedout-ar-settings")
    }
}
