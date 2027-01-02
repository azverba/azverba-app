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
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/** Renders the rebuilt Today screen against the recorded fixtures and checks what it opens on. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayDecisionUiTest(private val ar: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "arabic={0}")
        fun cases() = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
    }

    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var asleep = false

    private fun repo(): Repository {
        context.getSharedPreferences("qenglish-welcome", Context.MODE_PRIVATE).edit().clear().commit()
        return Repository(context).also { runBlocking { it.saveSetting("language", if (ar) "ar" else "en") } }
    }

    private fun fixtureServer(): MockWebServer {
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (asleep) return MockResponse().setResponseCode(503).setBody("""{"detail":"Service waking up"}""")
                val x = f.getJSONObject("get").optJSONObject(request.requestUrl!!.encodedPath)
                return if (x == null) MockResponse().setResponseCode(503)
                else MockResponse().setResponseCode(x.getInt("status")).setHeader("Content-Type", "application/json").setBody(x.get("body").toString())
            }
        }
        server.start()
        return server
    }

    private fun ready(m: AppModel) {
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            m.state.value.ready && !m.state.value.busy
        }
        throughLaunchHold(compose)
        repeat(12) { Thread.sleep(60); compose.waitForIdle() }
    }

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-today/$name-${if (ar) "ar" else "en"}.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { im.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun mount(r: Repository): AppModel {
        val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
        fun set(k: String, v: Any) { Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(r, v) }
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-visual-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token").put("expires_local", System.currentTimeMillis() + 3_600_000))
        WelcomePrefs.finish(context)
        val m = AppModel(r)
        compose.setContent { QEnglish(m) }
        ready(m)
        return m
    }

    private lateinit var server: MockWebServer

    @After fun tearDown() { if (::server.isInitialized) server.shutdown() }

    @Test fun todayOpensOnOneEnglishDecisionLineAndTheEightSections() {
        server = fixtureServer()
        mount(repo())
        // The decision line is the first thing on Today, and it is one English sentence.
        val node = compose.onNodeWithTag("today-decision")
        node.assertExists().assertIsDisplayed()
        val text = node.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text
        assertTrue(text, text.trim().endsWith("."))
        // The decision line is one sentence. The English wording is only asserted in the English
        // case: this test is parameterized, and the Arabic line is Arabic.
        if (!ar) {
            assertTrue(text, text.startsWith("Today's decision"))
            assertEquals(text, 1, text.split(". ").size)
        } else {
            assertTrue(text, text.startsWith("قرار النهاردة"))
            assertEquals(text, 1, text.split("\u002e ").size)
        }
        // This is Today as a learner first meets it: no account and nothing finished yet, so the
        // decision line is the no-account one, it points at Learn, and the save-or-keep-going
        // decision card is not shown before he has done anything to save.
        compose.onNodeWithText(if (ar) "القسم اللي بعده" else "Next section").assertExists()
        compose.onAllNodesWithTag("guest-decision-sign-in").assertCountEquals(0)
        // The eight sections are the app's navigation, but they are not the opening screen: the
        // first five minutes belong to one thing. They are one tap away, in plan order.
        assertTrue(
            "the eight sections must not be the first view any more",
            compose.onAllNodesWithTag("section-index").fetchSemanticsNodes().isEmpty(),
        )
        shot("today-top")
        openMoreForToday(compose)
        listOf("Today", "Decide", "Supplier", "Inspect", "Report", "Reference", "Learn", "Progress").forEach {
            compose.onAllNodesWithText(it).fetchSemanticsNodes().let { n -> assertTrue("$it missing", n.isNotEmpty()) }
        }
        compose.onNodeWithTag("page-scroll").performTouchInput { swipeUp() }
        compose.waitForIdle()
        shot("today-sections")
        compose.onNodeWithTag("page-scroll").performTouchInput { swipeUp() }
        compose.waitForIdle()
        shot("today-more")
    }

    /**
     * Every section in the plan ships in this build, so a section row opens a real screen. This
     * used to click Decide and assert the honest "in the plan, not built yet" panel, which was
     * true when Decide was unbuilt; the panel is still in the app for a section that is not
     * built, but no section is in that state now. What must hold today is that the row opens the
     * screen, not a dead end.
     */
    @Test fun aSectionRowOpensARealScreenInsteadOfADeadEnd() {
        server = fixtureServer()
        mount(repo())
        openMoreForToday(compose)
        compose.onNodeWithText("Decide").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(if (ar) "لوطات اتقررت" else "Lots decided").assertExists()
        compose.onNodeWithText(if (ar) "في الخطة. لسه مش مبني." else "In the plan. Not built yet.").assertDoesNotExist()
        shot("section-decide")
    }

    @Test fun theDecisionLineStillFillsFromTheSavedCopyWhenTheBackendIsAsleep() {
        server = fixtureServer()
        val r = repo()
        mount(r)
        compose.onNodeWithTag("today-decision").assertExists()
        asleep = true
        compose.onNodeWithText(if (ar) "المزيد النهارده" else "More for today").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(if (ar) "تحديث الخطة والتقدم" else "Refresh plan and progress").performScrollTo().performClick()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("today-decision").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(20) { Thread.sleep(100); compose.waitForIdle() }
        compose.onNodeWithTag("today-decision").assertExists()
        compose.onNodeWithTag("page-scroll").performTouchInput { swipeDown() }
        compose.waitForIdle()
        shot("today-offline")
    }
}
