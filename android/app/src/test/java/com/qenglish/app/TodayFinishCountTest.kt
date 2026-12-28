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
 * Finishing the one thing lands him on the same number Today shows. The count on the finish screen
 * is not a second figure that could drift: it is drawn by the same line from the same analytics, and
 * this pins that the two agree, with the lesson open in front of him.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayFinishCountTest(private val ar: Boolean) {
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
        // The test reports folder is the one folder CI already keeps for every run, so the picture
        // travels with it and can be looked at afterwards instead of only existing inside the runner.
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

    private fun text(tag: String): String =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }

    private fun settle(m: AppModel) {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && !m.state.value.ready) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    @Test
    fun finishingTheOneThingShowsTheSameCountAsToday() {
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        val oneThingId = f.getJSONObject("get").getJSONObject("/recommendations").getJSONObject("body")
            .getJSONArray("lessons").getJSONObject(0).getString("id")
        // The lesson he opens is the one the packaged course already holds, marked complete the way
        // the server would return it once he finishes: real content, not a mock paragraph.
        val finishedLesson = JSONObject(PackagedCourse(context).read("lessons/$oneThingId")!!).put("completed", true)
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                calls.add("${request.method} $path")
                if (path == "/lessons/$oneThingId")
                    return MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                        .setBody(finishedLesson.toString())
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
            settle(m)
            set("signedIn", true)
            runBlocking {
                listOf("today", "analytics", "recommendations", "lessons/$oneThingId").forEach { path ->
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
            val onToday = text("one-thing-count")
            shot(if (ar) "today-count-ar" else "today-count-en")

            compose.onNodeWithTag("one-thing-start").performScrollTo().performClick()
            compose.waitUntil(20_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithTag("lesson-count").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("lesson-count").performScrollTo().assertIsDisplayed()
            shot(if (ar) "lesson-finish-ar" else "lesson-finish-en")
            Assert.assertEquals("the finish screen must not disagree with Today", onToday, text("lesson-count"))
        } finally {
            server.shutdown()
        }
    }
}
