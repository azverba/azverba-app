package com.qenglish.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * The Today screen during a cold start: the saved copy is on screen from the first frame,
 * the waking note says the server is coming up, and the red banner does not appear even
 * though the server answers nothing. Rendered so the state can be looked at.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColdStartScreenTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer

    @After fun tearDown() { if (::server.isInitialized) server.shutdown() }

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-today/$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { im.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun coldStartShowsTheSavedCopyAndNeverTheBanner() {
        context.deleteDatabase("learning.db")
        context.getSharedPreferences("qenglish-welcome", Context.MODE_PRIVATE).edit().clear().commit()
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        var asleep = false
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (asleep) return MockResponse().setResponseCode(503).setBody("""{"detail":"Service waking up"}""")
                val x = f.getJSONObject("get").optJSONObject(request.requestUrl!!.encodedPath)
                return if (x == null) MockResponse().setResponseCode(503)
                else MockResponse().setResponseCode(x.getInt("status")).setHeader("Content-Type", "application/json").setBody(x.get("body").toString())
            }
        }
        server.start()
        val r = Repository(context).also { runBlocking { it.saveSetting("language", "en") } }
        val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
        fun set(k: String, v: Any) { Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(r, v) }
        set("wire", wire); set("auth", wire); set("owner", "synthetic-cold-start-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token").put("expires_local", System.currentTimeMillis() + 3_600_000))
        // cacheGetWaking refuses to fetch for a signed-out repo, and only restore() sets this flag,
        // which has not run yet: the saved copies below need the learner signed in.
        set("signedIn", true)

        // The learner has opened the app before: these are his saved copies. Each one is retried
        // until the store actually holds it, because on a loaded box a single fetch can miss and
        // then the screen has no saved copy to prefer - which is what made this test alternate.
        runBlocking {
            listOf("today", "analytics", "recommendations").forEach { path ->
                var saved = false
                repeat(8) {
                    if (!saved)
                        saved = runCatching { r.cacheGetWaking(path, {}) {}.first.isNotBlank() }
                            .getOrDefault(false)
                }
                assertTrue("the learner's saved copy of $path must exist before the server sleeps", saved)
            }
        }
        // Now the server is asleep, as it is after a free-tier pause.
        asleep = true

        WelcomePrefs.finish(context)
        val m = AppModel(r)
        // restore() runs on the model's own coroutine and resets the owner to this device's local
        // profile. Everything below needs the learner's own saved copies, so the model is allowed
        // to settle first and only then are the owner, the session and the flag put in place -
        // before the screen composes, not after, or the screen reads the local owner's empty cache
        // and honestly says the decision is on hold.
        runBlocking {
            val deadline = System.currentTimeMillis() + 10_000
            while (!m.state.value.ready && System.currentTimeMillis() < deadline) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
        }
        set("owner", "synthetic-cold-start-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token").put("expires_local", System.currentTimeMillis() + 3_600_000))
        set("signedIn", true)
        // Mount Today the way the app does, with the learner signed in from the first frame. Flipping
        // the model's state after it settled re-triggered the load against the deliberately sleeping
        // server, so the decision card never came back.
        compose.setContent {
            QEnglishTheme(dark = false, arabic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Home(m, m.state.value.copy(signedIn = true), initialRoute = "today")
                }
            }
        }
        compose.waitUntil(40_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            m.state.value.ready && !m.state.value.busy
        }
        // The owner was already restored to the learner above, before the screen composed.
        compose.waitUntil(40_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("today-decision").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(10) { Thread.sleep(60); compose.waitForIdle() }

        assertTrue("the red banner must stay away: ${m.state.value.error}", m.state.value.error.isEmpty())
        val decision = compose.onNodeWithTag("today-decision")
            .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString(" ") { it.text }
        assertTrue("the saved plan must drive the decision line, got: $decision", decision.contains("start with vocabulary"))
        assertFalse("the screen must not say the decision is on hold", decision.contains("on hold"))
        assertTrue("the waking note must say the server is coming up, got: ${m.state.value.note}", m.state.value.note.contains("السيرفر"))
        println("DEBUG cold-start screen decision=[$decision] note=[${m.state.value.note}] error=[${m.state.value.error}]")
        shot("today-cold-start-en")
    }
}
