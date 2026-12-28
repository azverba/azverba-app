package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.*
import org.json.JSONObject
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
 * The writing task is what makes a lesson something he produces, so the screen has to behave like a
 * teacher is on the other end: the lesson cannot be marked done until he has written the task and
 * the app has read it, what he wrote is what gets sent, and the correction that comes back is shown
 * next to the sentence he wrote.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LessonWritingUiTest {
    @get:Rule
    val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private val graded = JSONObject(
        """
        {"verdict":"partly",
         "right":["You named the lot."],
         "wrong":[{"what":"The sample size is missing","why":"The task asked for the sample."}],
         "correction":{"original":"6 cartons cracked","corrected":"6 of 80 cartons were cracked",
                       "why":"Name the sample so the finding can be checked."},
         "checks":{"states_observation":true,"no_invented_cause":true,"names_lot_and_sample":false,"grammatical":true},
         "model_answer":"In lot CT-18, 6 of 80 cartons were found cracked during inspection.",
         "task":"Write two NCR sentences about 6 cracked cartons in a sample of 80 from lot CT-18."}
        """.trimIndent(),
    )

    private val server = MockWebServer()

    private var transferResponder: (RecordedRequest) -> MockResponse =
        { MockResponse().setResponseCode(200).setBody(graded.toString()) }

    private fun model(): AppModel {
        context.deleteDatabase("learning.db")
        // The signed-in server copy of a lesson: the packaged lesson itself, so the screen is
        // online with his progress loaded. Without a lesson answer the repository falls back to
        // the packaged copy and marks the screen offline, and the finish button then reads
        // "Connect and reopen..." instead of "Complete lesson" / "Finish as needs-review" --
        // which is the correct offline behaviour, but not the state these tests are about.
        val bundle = JSONObject(context.assets.open("offline_course05.json").bufferedReader().use { it.readText() })
        val lessons = bundle.getJSONObject("lessons")
        val lessonBodies = lessons.keys().asSequence().associateWith { lessons.getJSONObject(it).toString() }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/transfer/model-confirm") ->
                        MockResponse().setResponseCode(200)
                            .setBody("{\"transfer_state\":\"needs_review\",\"needs_review\":true}")
                    path.endsWith("/transfer") -> transferResponder(request)
                    path.contains("/complete") ->
                        MockResponse().setResponseCode(200)
                            .setBody("{\"completed\":true,\"note\":\"saved\"}")
                    request.method == "GET" && lessonBodies.containsKey(path.substringAfterLast('/')) ->
                        MockResponse().setResponseCode(200)
                            .setBody(lessonBodies.getValue(path.substringAfterLast('/')))
                    else -> MockResponse().setResponseCode(404).setBody("{\"detail\":\"not in this test\"}")
                }
            }
        }
        server.start()
        val repo = Repository(context)
        // An in-memory settings store answers at once; the device store is created per
        // application instance and a second one on the same file waits for the first one's lock,
        // which left restore() -- and the owner it flips to the local profile -- racing the test.
        val settings = HashMap<String, String>()
        repo.settingsRead = { key, default -> settings[key] ?: default }
        repo.settingsWrite = { key, value -> settings[key] = value }
        fun set(name: String, value: Any) {
            Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
        }
        val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
        set("wire", wire)
        set("auth", wire)
        val m = AppModel(repo)
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && !m.state.value.ready) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("the model never finished restoring", m.state.value.ready)
        // restore() ran on the model's own coroutine and left the learner signed out under the
        // local profile, overwriting any owner/session set before it. The writing gate is a
        // signed-in, online state, so both are pinned here, after restore, the way the other
        // signed-in UI tests do it. signedIn is its own flag: a session field alone does not
        // make cacheGet go to the server, it serves the packaged copy as offline instead.
        set("owner", "synthetic-writing-ui")
        set("session", obj("access_token" to "not-a-live-token", "expires_local" to (System.currentTimeMillis() + 3_600_000)))
        set("signedIn", true)
        return m
    }

    /** A lesson from the packaged course that carries a writing task, so this is the real copy. */
    private fun lessonWithTask(): Pair<String, String> {
        val bundle = JSONObject(context.assets.open("offline_course05.json").bufferedReader().use { it.readText() })
        val lessons = bundle.getJSONObject("lessons")
        for (id in lessons.keys()) {
            val body = lessons.getJSONObject(id).optJSONObject("body") ?: continue
            val task = body.optString("transfer")
            if (task.isNotEmpty()) return id to task
        }
        throw AssertionError("the packaged course has no lesson with a writing task")
    }

    private fun show(m: AppModel, id: String) {
        compose.setContent {
            QEnglishTheme(arabic = false, dark = false) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                    Lesson(m, AppState(ready = true), id)
                }
            }
        }
        compose.waitUntil(15_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("transfer-field").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("Complete lesson").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * The button that finishes the lesson, found by its own words rather than by a tag. A disabled
     * Compose button carries no OnClick action, so this must not ask for one: the node is the
     * button, and its own semantics say whether it can be pressed.
     */
    private fun completeButton() = compose.onNodeWithText("Complete lesson")

    @Test fun theLessonCannotBeFinishedUntilHeWritesAndTheAppHasReadIt() {
        try {
            val (id, task) = lessonWithTask()
            val m = model()
            show(m, id)

            // The task is on the screen in the lesson's own words, with somewhere to write.
            assertTrue("the lesson's own task is not on the screen",
                compose.onAllNodesWithText(task, substring = true).fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithTag("transfer-submit").assertExists()

            // Nothing written yet: the lesson cannot be marked done.
            completeButton().assertIsNotEnabled()

            // He writes his sentence and asks for it to be read.
            compose.onNodeWithTag("transfer-field").performScrollTo().performTextInput("I found 6 cartons cracked in lot CT-18.")
            compose.waitForIdle()
            compose.onNodeWithTag("transfer-submit").assertIsEnabled()
            compose.onNodeWithTag("transfer-submit").performScrollTo().performClick()

            compose.waitUntil(15_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithTag("transfer-verdict").fetchSemanticsNodes().isNotEmpty()
            }

            // What he wrote is what was sent, and it went to this lesson's own grading endpoint.
            // The screen reads other things on its way here, so the transfer request is picked out
            // of the queue by its path rather than taken as the first one.
            var sent: RecordedRequest? = null
            val sentBy = System.currentTimeMillis() + 15_000
            while (sent == null && System.currentTimeMillis() < sentBy) {
                val r = server.takeRequest(2, TimeUnit.SECONDS) ?: continue
                if (r.path.orEmpty().endsWith("/lessons/$id/transfer")) sent = r
            }
            assertTrue("the app never asked for the sentence to be read", sent != null)
            assertEquals("POST", sent!!.method)
            val body = sent.body.readUtf8()
            assertTrue("his sentence was not what the app sent: $body",
                body.contains("6 cartons cracked in lot CT-18"))

            // The verdict and the one correction are shown, in the lesson's own terms.
            val verdict = compose.onNodeWithTag("transfer-verdict")
            verdict.assertExists()
            verdict.assert(hasText("Partly there", substring = true))
            compose.onNodeWithTag("transfer-corrected").assertExists()
            compose.onNodeWithText("6 of 80 cartons were cracked", substring = true).assertExists()

            // Partly is not finished: direct completion stays blocked, the model answer is not
            // shown as a shortcut at this first failure, and he is told to fix it and retry.
            completeButton().assertIsNotEnabled()
            compose.onNodeWithTag("transfer-retry-hint").assertExists()
            compose.onAllNodesWithTag("transfer-model").fetchSemanticsNodes()
                .also { assertTrue("model answer shown at first failure", it.isEmpty()) }

            // He applies the fix, edits his own sentence and checks again; only a verdict that
            // meets the task opens full completion.
            val meets = JSONObject(graded.toString()).put("verdict", "meets")
            transferResponder = { MockResponse().setResponseCode(200).setBody(meets.toString()) }
            compose.onNodeWithTag("transfer-apply").performScrollTo().performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("transfer-submit").assertIsEnabled()
            compose.onNodeWithTag("transfer-submit").performScrollTo().performClick()
            compose.waitUntil(15_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithText("You did the task", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            completeButton().assertIsEnabled()
        } finally {
            server.shutdown()
        }
    }

    @Test fun choosingTheModelNeedsRewriteOrExplicitUnderstandingThenClosesNeedsReview() {
        try {
            val (id, _) = lessonWithTask()
            val m = model()
            show(m, id)
            compose.onNodeWithTag("transfer-field").performScrollTo().performTextInput("I found 6 cartons cracked in lot CT-18.")
            compose.waitForIdle()
            compose.onNodeWithTag("transfer-submit").assertIsEnabled()
            compose.onNodeWithTag("transfer-submit").performScrollTo().performClick()
            compose.waitUntil(15_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithTag("transfer-model-show").fetchSemanticsNodes().isNotEmpty()
            }
            completeButton().assertIsNotEnabled()

            // He chooses the model; seeing it alone does not open completion.
            compose.onNodeWithTag("transfer-model-show").performScrollTo().performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("transfer-model").assertExists()
            compose.onNodeWithTag("transfer-model-confirm").assertIsNotEnabled()
            completeButton().assertIsNotEnabled()

            // Explicit understanding is what opens the deferred close, named needs-review and
            // never mastery.
            compose.onNodeWithTag("transfer-understood").performScrollTo().performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("transfer-model-confirm").assertIsEnabled()
            compose.onNodeWithTag("transfer-model-confirm").performScrollTo().performClick()
            compose.waitUntil(15_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithTag("transfer-needs-review").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("not mastery", substring = true).assertExists()
            compose.onNodeWithText("Finish as needs-review").assertIsEnabled()

            var sent: RecordedRequest? = null
            val sentBy = System.currentTimeMillis() + 15_000
            while (sent == null && System.currentTimeMillis() < sentBy) {
                val r = server.takeRequest(2, TimeUnit.SECONDS) ?: continue
                if (r.path.orEmpty().endsWith("/lessons/$id/transfer/model-confirm")) sent = r
            }
            assertTrue("model confirmation was never sent", sent != null)
            assertTrue(sent!!.body.readUtf8().contains("\"understood\":true"))
        } finally {
            server.shutdown()
        }
    }

    @Test fun draftIsRestoredAndAProviderFailureDefersWithoutShowingTheModel() {
        try {
            val (id, _) = lessonWithTask()
            transferResponder = {
                MockResponse().setResponseCode(503)
                    .setBody("{\"code\":\"provider\",\"detail\":\"unavailable\"}")
            }
            val m = model()
            // A draft saved before leaving is restored on return, before any new judgement.
            kotlinx.coroutines.runBlocking {
                m.repo.draft("lesson-transfer:$id", "Draft saved before leaving.")
            }
            show(m, id)
            compose.waitUntil(15_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithText("Draft saved before leaving.", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("transfer-submit").assertIsEnabled()
            compose.onNodeWithTag("transfer-submit").performScrollTo().performClick()
            compose.waitUntil(15_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithTag("transfer-needs-review").fetchSemanticsNodes().isNotEmpty()
            }
            // Deferred, not trapped and not rewarded: needs-review close is open, his text is
            // still there, and no model answer was handed over.
            compose.onNodeWithText("Draft saved before leaving.", substring = true).assertExists()
            compose.onAllNodesWithTag("transfer-model").fetchSemanticsNodes()
                .also { assertTrue("model answer shown on provider failure", it.isEmpty()) }
            compose.onNodeWithText("Finish as needs-review").assertIsEnabled()
        } finally {
            server.shutdown()
        }
    }
}
