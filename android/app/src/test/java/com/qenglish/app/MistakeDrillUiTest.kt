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
 * Renders his own-mistakes drill: the card on Today, the drill screen, a wrong answer and a
 * right one. The server in this test answers every AI call with 503, so the drill is exercised
 * exactly as it runs when the free AI is asleep.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MistakeDrillUiTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-mistakes/$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { im.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @After fun tearDown() { if (::server.isInitialized) server.shutdown() }

    private fun seed(): List<Mistake> =
        listOf(
            Mistake(
                original = "I use sampling plan",
                corrected = "I use the sampling plan",
                rule = "A singular countable noun needs an article.",
                kind = MistakeKind.ARTICLES,
                sentence = "I use sampling plan, ISO 2859-1, and the lot stays on hold until the result is recorded.",
                times = 3, correct = 0, lastSeen = 1L,
            ),
            Mistake(
                original = "The lot size set the sample",
                corrected = "The lot size sets the sample",
                rule = "Third person singular takes -s in the present simple.",
                kind = MistakeKind.AGREEMENT,
                sentence = "I use sampling plan, ISO 2859-1, and the lot size set the sample for the inspector.",
                times = 2, correct = 0, lastSeen = 2L,
            ),
            Mistake(
                original = "I wait the result",
                corrected = "I wait for the result",
                rule = "Wait takes 'for' before the thing you wait for.",
                kind = MistakeKind.PREPOSITION,
                sentence = "The lot stays on hold and I wait the result before I release it.",
                times = 1, correct = 0, lastSeen = 3L,
            ),
        )

    private fun mount(ar: Boolean) {
        context.getSharedPreferences("qenglish-welcome", Context.MODE_PRIVATE).edit().clear().commit()
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                // Every AI correction is unavailable in this test.
                if (request.requestUrl!!.encodedPath == "/writing/evaluate")
                    return MockResponse().setResponseCode(503)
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
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-mistake-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token").put("expires_local", System.currentTimeMillis() + 3_600_000))
        runBlocking { r.draft(MistakeBook.PATH, MistakeBook.encode(seed())) }
        WelcomePrefs.finish(context)
        val m = AppModel(r)
        compose.setContent { QEnglish(m) }
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            m.state.value.ready && !m.state.value.busy
        }
        // restore() ran on the model's own coroutine and left the learner signed out; the mistake
        // book and its cards belong to a signed-in learner, so both the repo and the state the
        // screens read are signed in here.
        set("owner", "synthetic-root-mistake-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token").put("expires_local", System.currentTimeMillis() + 3_600_000))
        set("signedIn", true)
        AppModel::class.java.getDeclaredField("mutable").apply { isAccessible = true }
            .get(m).let { (it as kotlinx.coroutines.flow.MutableStateFlow<AppState>).value = it.value.copy(signedIn = true) }
        throughLaunchHold(compose)
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("today-decision").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(10) { Thread.sleep(60); compose.waitForIdle() }
    }

    private fun openDrill() {
        openMoreForToday(compose)
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mistakes-line").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("mistakes-open").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("drill-progress").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun theTodayCardNamesHisOwnMistakes() {
        mount(false)
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("mistakes-line").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("mistakes-line").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("mistakes-open").performScrollTo()
        compose.waitForIdle()
        shot("today-mistakes-card")
    }

    @Test fun theDrillShowsHisSentenceAndAsksHimToProduceItAgain() {
        mount(false)
        openDrill()
        compose.onNodeWithTag("drill-sentence").assertExists()
        compose.onNodeWithTag("drill-original").assertExists()
        compose.onNodeWithTag("drill-corrected").assertExists()
        shot("drill-open")

        // A wrong attempt keeps the mistake in front of him and shows the right sentence again.
        compose.onNodeWithTag("drill-field").performScrollTo().performTextInput("I use sampling plan")
        compose.onNodeWithText("Check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("drill-wrong").assertExists()
        compose.onNodeWithTag("drill-wrong").performScrollTo()
        compose.waitForIdle()
        shot("drill-wrong")

        // The right one is accepted and moves it back.
        compose.onNodeWithTag("drill-field").performTextClearance()
        compose.onNodeWithTag("drill-field").performTextInput("I use the sampling plan.")
        compose.onNodeWithText("Check").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("drill-right").assertExists()
        compose.onNodeWithTag("drill-right").performScrollTo()
        compose.waitForIdle()
        shot("drill-right")
    }

    @Test fun theStoredMistakesSurviveTheSessionOnThePhone() {
        mount(false)
        openDrill()
        compose.onNodeWithTag("drill-field").performScrollTo().performTextInput("I use sampling plan")
        compose.onNodeWithText("Check").performScrollTo().performClick()
        compose.waitForIdle()
        // The miss was written back to the phone, not only to the screen.
        //
        // The write is the screen's own coroutine (m.read { MistakeBook.answered(...) }), so reading
        // the store straight after the tap races it: on a slow runner the read sometimes lands first
        // and the test reported times=3 as if the app had lost the mistake. Wait for the store to
        // show the write, bounded, and fail with what it actually held if it never does.
        var stored: List<Mistake> = emptyList()
        try {
            // Fifteen seconds, not five: the write is a coroutine plus a Room round trip, and a
            // loaded CI box has taken longer than five to land it. The bound is there to fail the
            // test eventually, not to time the runner.
            compose.waitUntil(15_000) {
                stored = runBlocking { MistakeBook.load(repo) }
                stored.any { it.original == "I use sampling plan" && it.times == 4 }
            }
        } catch (e: Throwable) {
            val seen = stored.firstOrNull { it.original == "I use sampling plan" }
            // Say which link broke, not only that the store did not change: the verdict the screen
            // showed, what the field actually holds, whether the button was live, and the whole
            // store. Without these the message only says "not written" and guesses follow.
            val verdict =
                when {
                    compose.onAllNodesWithTag("drill-wrong").fetchSemanticsNodes().isNotEmpty() -> "wrong"
                    compose.onAllNodesWithTag("drill-right").fetchSemanticsNodes().isNotEmpty() -> "right"
                    else -> "none"
                }
            val field =
                runCatching {
                    compose.onNodeWithTag("drill-field").fetchSemanticsNode()
                        .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text
                }.getOrDefault("<unreadable>")
            val corrected =
                runCatching {
                    compose.onNodeWithTag("drill-corrected").fetchSemanticsNode()
                        .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
                }.getOrDefault("<unreadable>")
            val checkEnabled =
                runCatching {
                    compose.onNodeWithText("Check").fetchSemanticsNode()
                        .config[androidx.compose.ui.semantics.SemanticsProperties.Disabled]
                    false
                }.getOrDefault(true)
            throw AssertionError(
                "the miss was never written back as times=4; the store held " +
                    (seen?.let { "times=" + it.times } ?: "no such mistake") +
                    " after 15s. verdict=$verdict field=\"$field\" corrected=\"$corrected\" " +
                    "checkEnabled=$checkEnabled store=" +
                    stored.joinToString("; ") { it.original + "->" + it.times },
                e,
            )
        }
    }

    @Test fun theDrillInArabic() {
        mount(true)
        openDrill()
        shot("drill-ar")
    }
}
