package com.qenglish.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/** Structure repair 0.15.2: guided next step, calm library, honest writing presentation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StructureUiTest {
    @get:Rule
    val compose =
        androidx.compose.ui.test.junit4.createAndroidComposeRule<
            androidx.activity.ComponentActivity
        >()
    private val fixtures: JSONObject by lazy {
        JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
    }
    private val server = MockWebServer()
    private lateinit var model: AppModel
    private lateinit var wire: Wire

    @Before
    fun start() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    val path = r.requestUrl!!.encodedPath
                    val section = if (r.method == "GET") "get" else "post"
                    val value = fixtures.getJSONObject(section).optJSONObject(path)
                    // The shared fixture describes the lot-7782 submission. For the thin
                    // gibberish submission, echo that input so qualitative feedback on
                    // screen always matches what was actually typed.
                    if (
                        r.method == "POST" && path == "/writing/evaluate" &&
                            r.body.readUtf8().contains("ncjvkhvkvbk") && value != null
                    ) {
                        val body = JSONObject(value.get("body").toString())
                        val fb = body.getJSONObject("feedback")
                        fb.put("corrected_text", "hello ncjvkhvkvbk")
                        fb.put("professional_text", "hello ncjvkhvkvbk")
                        fb.put("errors", org.json.JSONArray())
                        body.getJSONObject("submission").put("original_text", "hello ncjvkhvkvbk")
                        return MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(body.toString())
                    }
                    return if (value != null)
                        MockResponse()
                            .setResponseCode(value.getInt("status"))
                            .setHeader("Content-Type", "application/json")
                            .setBody(value.get("body").toString())
                    else
                        MockResponse()
                            .setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("{\"detail\":\"Unconfigured synthetic route\"}")
                }
            }
        server.start()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val repo = Repository(context)
        wire =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(
                    okhttp3.OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build()
                )
                .build()
                .create(Wire::class.java)
        fun set(name: String, value: Any) {
            Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
        }
        // Test-only reflection keeps production authentication and endpoints unchanged.
        set("wire", wire)
        set("auth", wire)
        set("owner", "synthetic-structure-learner")
        set(
            "session",
            JSONObject()
                .put("access_token", "synthetic-not-a-live-token")
                .put("expires_local", System.currentTimeMillis() + 3_600_000),
        )
        model = AppModel(repo)
    }

    @After fun stop() = server.shutdown()

    /**
     * These screens are the signed-in ones: recommendations, the plan and the next lesson are
     * account features, and the app opens signed out on purpose. Opening the model resets the
     * session fields, so the learner is signed back in here, on the repo the model already holds,
     * and the state handed to the screen says so. Otherwise every screen is asked for a signed-out
     * learner and the account panels are correctly absent.
     */
    private fun signIn() {
        fun set(name: String, value: Any) {
            Repository::class.java.getDeclaredField(name).apply { isAccessible = true }
                .set(model.repo, value)
        }
        set("wire", wire)
        set("auth", wire)
        set("owner", "synthetic-structure-learner")
        set(
            "session",
            JSONObject()
                .put("access_token", "synthetic-not-a-live-token")
                .put("expires_local", System.currentTimeMillis() + 3_600_000),
        )
        set("signedIn", true)
    }

    /**
     * Let the model finish its own session restore before anything is signed in by hand. The
     * restore begins by setting signed in to false and then looks for a session in the device's
     * settings; a sign-in written before it lands is wiped by it, and the screens then correctly
     * refuse to draw account content for a learner they cannot see.
     */
    private fun settle() {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && !model.state.value.ready) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    private fun show(route: String, ar: Boolean = false) {
        settle()
        signIn()
        // This is a "from existing evidence" screen: the learner already has a plan, analytics and
        // recommendations, so they are fetched here first, with retries, and the screen then reads
        // saved copies instead of racing its own first load on a loaded box.
        runBlocking {
            listOf("today", "analytics", "recommendations").forEach { path ->
                var saved = false
                repeat(8) {
                    if (!saved)
                        saved = runCatching { model.repo.cacheGetWaking(path, {}, {}).first.isNotBlank() }
                            .getOrDefault(false)
                }
                assertTrue("the learner's saved copy of $path must exist before the screen opens", saved)
            }
        }
        compose.setContent {
            val base by model.state.collectAsState()
            val s = base.copy(arabic = ar, signedIn = true)
            QEnglishTheme(dark = false, arabic = ar) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Home(model, s, initialRoute = route)
                }
            }
        }
    }

    private fun idle() {
        compose.waitUntil(60_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            !model.state.value.busy
        }
        repeat(10) {
            Thread.sleep(40)
            compose.waitForIdle()
        }
    }

    private fun awaitText(text: String) {
        try {
            compose.waitUntil(60_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            // Say what the screen actually showed instead of only that the text was missing.
            throw AssertionError(
                "AWAIT-FAIL wanted=$text busy=${model.state.value.busy} error=${model.state.value.error} " +
                    "signedIn=${model.state.value.signedIn} tree=" +
                    runCatching { compose.onRoot().printToString(8) }.getOrDefault("no tree"),
                e,
            )
        }
    }

    private fun shot(name: String) {
        val f = File("build/structure15/$name.png")
        f.parentFile?.mkdirs()
        val v = compose.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(b)) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun learnOpensWithGuidedNextStepFromExistingEvidence() {
        show("learn")
        awaitText("Your next step")
        idle()
        val top =
            fixtures
                .getJSONObject("get")
                .getJSONObject("/recommendations")
                .getJSONObject("body")
                .getJSONArray("lessons")
                .getJSONObject(0)
        compose.onNodeWithText("Your next step").performScrollTo().assertExists()
        compose.onNodeWithText(top.getString("title")).performScrollTo().assertExists()
        compose.onNodeWithText("Start here").assertExists()
        // The library defaults to the band of the recommended lesson (B2 -> intermediate),
        // never the old unconditional beginner view.
        compose.onNodeWithText("Browse the library").performScrollTo().assertExists()
        compose.onNodeWithText("Intermediate B1/B2").performScrollTo().assertExists()
        // Per-item boilerplate is shown once per section, not repeated on every card.
        compose
            .onAllNodesWithText(
                "Suggested difficulty only; assessed CEFR is unchanged.",
                substring = true,
            )
            .assertCountEquals(1)
        shot("structure-learn-en")
    }

    @Test
    @Config(qualifiers = "w320dp-h844dp-mdpi")
    fun learnArabicNarrowShowsNextStep() {
        show("learn", ar = true)
        awaitText("خطوتك الجاية")
        idle()
        compose.onNodeWithText("خطوتك الجاية").performScrollTo().assertExists()
        compose.onNodeWithText("ابدأ هنا").assertExists()
        compose.onNodeWithText("تصفّح المكتبة").performScrollTo().assertExists()
        shot("structure-learn-ar-320")
    }

    @Test
    fun todayKeepsWorkSessionPrimaryAndAddsNextLesson() {
        show("today")
        // The first action on Today is the one thing waiting for him; the connected work session and
        // the next lesson sit behind "More for today", one tap away, which is where this test walks.
        awaitText("ONE THING WAITING")
        idle()
        compose.onNodeWithText("More for today").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        idle()
        awaitText("One next step. Your own work.")
        compose.onNodeWithText("TODAY'S STEP").assertExists()
        compose.onNodeWithText("One next step. Your own work.").performScrollTo().assertExists()
        // The next lesson is in the same panel: one tap, not a hidden screen.
        awaitText("Your next lesson")
        compose.onNodeWithText("Your next lesson").performScrollTo().assertExists()
        shot("structure-today-en")
    }

    @Test
    fun writingShortTextGetsHonestLabelNotScores() {
        show("writing")
        awaitText("Writing Lab")
        idle()
        compose
            .onNodeWithText("Your report / email")
            .performTextReplacement("hello ncjvkhvkvbk")
        compose.onNodeWithText("Review my writing").performClick()
        compose.waitUntil(60_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose
                .onAllNodesWithText("No scores for such a short text")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("AI review indicators").assertDoesNotExist()
        // Qualitative feedback still arrives for the same submission.
        compose.onNodeWithText("Corrected text").performScrollTo().assertExists()
        // The result area itself is the evidence: the honest label must be visible.
        compose.onNodeWithText("No scores for such a short text").performScrollTo()
        compose.waitForIdle()
        shot("structure-writing-thin-en")
        // One step further: the label body itself, fully in frame.
        compose
            .onNodeWithText("A number here would be a guess, not a measurement.", substring = true)
            .performScrollTo()
        compose.waitForIdle()
        shot("structure-writing-thin-label-en")
    }

    @Test
    fun writingFullTextStillShowsIndicators() {
        show("writing")
        awaitText("Writing Lab")
        idle()
        compose
            .onNodeWithText("Your report / email")
            .performTextReplacement(
                "We found 12 scratch in lot 7782 during inspection today."
            )
        compose.onNodeWithText("Review my writing").performClick()
        compose.waitUntil(60_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose
                .onAllNodesWithText("AI review indicators")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("No scores for such a short text").assertDoesNotExist()
        // Capture the actual scoring area, not only the input panel.
        compose.onNodeWithText("AI review indicators").performScrollTo()
        compose.waitForIdle()
        shot("structure-writing-full-en")
        // One step further: the score bars themselves, fully in frame.
        compose.onNodeWithText("Tone").performScrollTo()
        compose.waitForIdle()
        shot("structure-writing-full-scores-en")
    }

    @Test
    fun editingAfterSubmissionClearsStaleResultButKeepsDraft() {
        show("writing")
        awaitText("Writing Lab")
        idle()
        val submitted = "We found 12 scratch in lot 7782 during inspection today."
        compose.onNodeWithText("Your report / email").performTextReplacement(submitted)
        compose.onNodeWithText("Review my writing").performClick()
        compose.waitUntil(60_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("Corrected text").fetchSemanticsNodes().isNotEmpty()
        }
        // The review is finished: the draft must be editable again, not left locked.
        idle()
        // Editing the draft invalidates the previous feedback: it must disappear.
        compose
            .onNodeWithText("Your report / email")
            .performTextReplacement(submitted + " More detail.")
        compose.waitForIdle()
        compose.onNodeWithText("Corrected text").assertDoesNotExist()
        compose.onNodeWithText("AI review indicators").assertDoesNotExist()
        // The draft itself is preserved.
        compose.onNodeWithText(submitted + " More detail.").assertExists()
    }
}
