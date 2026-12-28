package com.qenglish.app

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit
import java.io.File

/**
 * The first five minutes: open the app, one thing is waiting, one button starts it, and the count is
 * on the screen. Everything else is behind "More for today".
 *
 * The learner here already has a plan, so the session is signed in on the model the screen already
 * holds, after the model's own restore has landed, and the panels are fetched once before the screen
 * opens. Signing in before the restore wipes the session, and the screen then correctly refuses to
 * draw account content.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayOneThingTest(private val ar: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "arabic={0}")
        fun cases() = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
    }

    @get:Rule
    val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun repo(): Repository {
        context.getSharedPreferences("qenglish-welcome", Context.MODE_PRIVATE).edit().clear().commit()
        return Repository(context).also { runBlocking { it.saveSetting("language", if (ar) "ar" else "en") } }
    }

    private fun shot(name: String) {
        // The reports folder is the one CI keeps for every run, so the picture can be looked at after
        // the run instead of only existing inside the runner.
        val f = File("build/reports/tests/testDebugUnitTest/evidence/$name.png")
        f.parentFile!!.mkdirs()
        val decor = compose.activity.window.decorView
        val b = android.graphics.Bitmap.createBitmap(decor.width, decor.height, android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnIdle { decor.draw(android.graphics.Canvas(b)) }
        f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        // The reports folder is wiped when the report is generated, so the picture also goes into
        // the log, where it survives the run and can be pulled out afterwards.
        println("EVIDENCE-BEGIN $name")
        println(java.util.Base64.getEncoder().encodeToString(f.readBytes()))
        println("EVIDENCE-END $name")
    }

    private fun settle(m: AppModel) {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && !m.state.value.ready) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    private fun openToday(m: AppModel, r: Repository) {
        settle(m)
        fun set(k: String, v: Any) {
            Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(r, v)
        }
        set("signedIn", true)
        runBlocking {
            listOf("today", "analytics", "recommendations").forEach { path ->
                runCatching { r.cacheGetWaking(path, {}, {}).first.isNotBlank() }
            }
        }
        compose.setContent {
            val base by m.state.collectAsState()
            val s = base.copy(arabic = ar, signedIn = true)
            QEnglishTheme(dark = false, arabic = ar) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Home(m, s, initialRoute = "today")
                }
            }
        }
        compose.waitForIdle()
        repeat(10) { Thread.sleep(40); compose.waitForIdle() }
    }

    @Test
    fun theOpeningScreenIsOneThingOneButtonAndTheCount() {
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                calls.add("${request.method} $path")
                val x = f.getJSONObject("get").optJSONObject(path)
                return if (x == null) MockResponse().setResponseCode(503)
                else MockResponse().setResponseCode(x.getInt("status"))
                    .setHeader("Content-Type", "application/json").setBody(x.get("body").toString())
            }
        }
        server.start()
        try {
            val r = repo()
            val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
            fun set(k: String, v: Any) {
                Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(r, v)
            }
            set("wire", wire); set("auth", wire)
            set("owner", "synthetic-root-visual-learner")
            set("session", JSONObject().put("access_token", "synthetic-not-a-live-token")
                .put("expires_local", System.currentTimeMillis() + 3_600_000))
            WelcomePrefs.finish(context)
            val m = AppModel(r)
            openToday(m, r)

            // What is waiting: one thing, named, with the reason he would care about.
            compose.waitUntil(10_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithTag("one-thing-title").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("one-thing-title").assertExists().assertIsDisplayed()
            // One way to start it, and only one: a second start button is the choice we removed.
            compose.onAllNodesWithText(if (ar) "ابدأ دلوقتي" else "Start now").assertCountEquals(1)
            compose.onNodeWithTag("one-thing-start").assertExists().assertIsDisplayed()
            // The count is on the opening screen, not two taps away.
            try {
                compose.waitUntil(10_000) {
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                    compose.onAllNodesWithTag("one-thing-count").fetchSemanticsNodes().isNotEmpty()
                }
            } catch (e: Throwable) {
                throw AssertionError(
                    "AWAIT-FAIL one-thing-count busy=${m.state.value.busy} signedIn=${m.state.value.signedIn} " +
                        "error=${m.state.value.error} calls=${calls} tree=" +
                        runCatching { compose.onRoot().printToString(6) }.getOrDefault("no tree"),
                    e,
                )
            }
            compose.onNodeWithTag("one-thing-count").assertExists().assertIsDisplayed()
            shot(if (ar) "today-ar" else "today-en")
        } finally {
            server.shutdown()
        }
    }

    /**
     * The app always has something ready. A learner who has never signed in, with no saved copy and
     * no connection, still opens Today to one named lesson from the course that ships inside the
     * app, and never to the empty card that made him close it.
     */
    @Test
    fun aLearnerWithNoAccountStillHasOneThingWaiting() {
        val r = repo()
        WelcomePrefs.finish(context)
        val m = AppModel(r)
        settle(m)
        compose.setContent {
            val base by m.state.collectAsState()
            val s = base.copy(arabic = ar)
            QEnglishTheme(dark = false, arabic = ar) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Home(m, s, initialRoute = "today")
                }
            }
        }
        compose.waitForIdle()
        repeat(10) { Thread.sleep(40); compose.waitForIdle() }
        compose.waitUntil(10_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("one-thing-title").fetchSemanticsNodes().isNotEmpty()
        }
        val shown = compose.onNodeWithTag("one-thing-title").fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString("") { it.text }
        val catalog = org.json.JSONArray(PackagedCourse(context).read("lessons")!!)
        val first = catalog.getJSONObject(0)
        val expected = if (ar) first.getString("title_ar") else first.getString("title")
        Assert.assertEquals("the first lesson of the packaged course is what is waiting", expected, shown)
        compose.onNodeWithText(if (ar) "مفيش حاجة مستنية. خطتك النهاردة خلصت." else "Nothing waiting. Your plan is clear for today.").assertDoesNotExist()
        compose.onNodeWithTag("one-thing-start").assertExists().assertIsDisplayed()
        shot(if (ar) "signed-out-one-thing-ar" else "signed-out-one-thing-en")
    }
}
