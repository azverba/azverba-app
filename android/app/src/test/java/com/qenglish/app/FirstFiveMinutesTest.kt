package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
import java.io.File

/**
 * The first five minutes, in one run, with no account and no server.
 *
 * A learner who has never signed in opens the app, is told one thing to do, gets one button, does
 * the task, finishes it on the phone, and sees it counted. Nothing here touches the network: there
 * is no account to call with and no connection to call over, which is the state a new learner is
 * actually in when he installs the app.
 *
 * This is the test the slice exists for. Before it, the finish button on this path posted to the
 * server, the post threw SignedOut, the app swallowed it by design, and the learner was left with a
 * button that looked like it worked and did nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstFiveMinutesTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    @After
    fun tearDown() {
        // Nothing to stop: the point of this test is that no server is ever started.
    }

    private fun idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun shot(name: String) {
        val f = File("build/screenshots-first5/$name.png")
        f.parentFile!!.mkdirs()
        val decor = compose.activity.window.decorView
        val b = android.graphics.Bitmap.createBitmap(decor.width, decor.height, android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnIdle { decor.draw(android.graphics.Canvas(b)) }
        f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        println("EVIDENCE-BEGIN $name")
        println(java.util.Base64.getEncoder().encodeToString(f.readBytes()))
        println("EVIDENCE-END $name")
    }

    private fun textOf(tag: String): String =
        compose.onNodeWithTag(tag).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .joinToString("") { it.text }

    @Test
    fun aLearnerWithNoAccountOpensFinishesAndSeesItCounted() {
        val repo = Repository(context)
        // No session is written anywhere: this is a fresh install. And no network: the device the
        // learner is holding on the bus is not the point of the screen.
        repo.networkAvailable = { false }
        WelcomePrefs.finish(context)
        val model = AppModel(repo)
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && !model.state.value.ready) {
            idle()
            Thread.sleep(20)
        }
        compose.setContent {
            val base by model.state.collectAsState()
            val s = base.copy(arabic = false, signedIn = false)
            QEnglishTheme(dark = false, arabic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Home(model, s, initialRoute = "today")
                }
            }
        }
        compose.waitForIdle()
        repeat(10) { Thread.sleep(40); compose.waitForIdle() }

        // 1. The cold open: one thing, named, with one way to start it.
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("one-thing-title").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("one-thing-title").assertIsDisplayed()
        compose.onAllNodesWithText("Start now").assertCountEquals(1)
        compose.onNodeWithTag("one-thing-start").assertIsDisplayed()
        shot("1-cold-open-one-thing")

        // 2. Start it.
        compose.onNodeWithTag("one-thing-start").performClick()
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("transfer-field").fetchSemanticsNodes().isNotEmpty()
        }
        shot("2-the-task")

        // 3. Do the task. The writing check needs an account, and the screen says so instead of
        //    leaving him with a finish button he cannot reach.
        compose.onNodeWithTag("transfer-field").performTextInput(
            "The lot is on hold and the batch is in the hold area. Could you confirm the expected delivery date?",
        )
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("transfer-account-note").fetchSemanticsNodes().isNotEmpty()
        }
        shot("3-task-written")

        // 4. Finish it, on this phone.
        compose.onNodeWithText("Finish — saved on this phone").performScrollTo().performClick()
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithText("✓ Saved on this phone — syncs when you sign in", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // 5. See it counted: the same line Today draws, showing the day he just finished.
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("lesson-count").fetchSemanticsNodes().isNotEmpty()
        }
        val count = textOf("lesson-count")
        assertTrue("the finish screen must show what he just did, not a blank line: '$count'", count.contains("1 this week"))
        shot("4-finished-and-counted")

        // 6. Back on Today the same figure is there: the number he saw when he finished is the
        //    number he sees when he opens the app again.
        // Back through the app's own navigation, the way he would: the Today item in the bar.
        // The nav item merges its icon's description into the item's own semantics, so the icon is
        // only findable in the unmerged tree.
        compose.onNodeWithContentDescription("today", useUnmergedTree = true).performClick()
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("one-thing-count").fetchSemanticsNodes().isNotEmpty()
        }
        val todayCount = textOf("one-thing-count")
        assertTrue("Today must show the completion he just made: '$todayCount'", todayCount.contains("1 this week"))
        // 7. The decision card: having finished as a guest, he is asked to save it by signing
        //    in or to keep going as a guest. Continuing dismisses the card and loses nothing.
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("guest-decision-sign-in").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("guest-decision-sign-in").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("guest-decision-continue").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(
            "continuing as a guest dismisses the decision card",
            compose.onAllNodesWithTag("guest-decision-sign-in").fetchSemanticsNodes().isEmpty(),
        )
        shot("5-today-after-finishing")
    }

    /**
     * Edge 1: the number must not dip when the queue drains.
     *
     * Signed out he earned "1 this week" on the phone. He signs in, the completion is sent, and the
     * account's figures are fetched. If the account's answer has not caught up yet, the day must
     * still be counted from the phone - the count is merged as a set of dates, so the same day in
     * both places is one day, and a day missing from the account is not a day lost.
     */
    @Test
    fun theCountHoldsWhileTheAccountHasNotCaughtUp() {
        val s = AppState(ready = true, arabic = false)
        val today = java.time.LocalDate.now().toString()
        val accountBehind = JSONObject().put("streak", 0).put("activity", org.json.JSONArray())
        val phone = JSONObject().put("streak", 1)
            .put("activity", org.json.JSONArray().put(JSONObject().put("date", today).put("actions", 1)))
        compose.setContent {
            QEnglishTheme(dark = false, arabic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    androidx.compose.foundation.layout.Column {
                        TodayCountLine(s, accountBehind, "behind", phone)
                        // The same day in both places is still one day, not two.
                        TodayCountLine(s, phone, "both", phone)
                    }
                }
            }
        }
        compose.waitForIdle()
        val behind = textOf("behind")
        val both = textOf("both")
        assertTrue("a day the account has not caught up with must still count: '$behind'", behind.contains("1 this week"))
        assertTrue("the same day in both places must count once: '$both'", both.contains("1 this week"))
    }

    /**
     * Edge 2: a refused completion leaves the queue but not his count.
     *
     * The drain posts the completion, the server refuses it with a 4xx that will not change by
     * trying again, and the item must not spin in the queue forever - and must not take the day with
     * it. A network failure or a 5xx is not a refusal: it stays queued and is retried.
     */
    @Test
    fun aRefusedCompletionLeavesTheQueueAndKeepsTheDay() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                val path = r.requestUrl!!.encodedPath
                return when {
                    path.contains("auth/v1/token") ->
                        MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                            .setBody("""{"access_token":"synthetic-not-a-live-token","expires_in":3600,"user":{"id":"synthetic-first5"}}""")
                    path.endsWith("/complete") ->
                        MockResponse().setResponseCode(422).setHeader("Content-Type", "application/json")
                            .setBody("""{"detail":"this lesson is not in the account's course"}""")
                    else -> MockResponse().setResponseCode(503)
                }
            }
        }
        server.start()
        try {
            val repo = Repository(context)
            val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
            fun set(k: String, v: Any) {
                Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(repo, v)
            }
            set("wire", wire)
            set("auth", wire)
            set("owner", "synthetic-first5")
            set("signedIn", true)
            set("session", JSONObject().put("access_token", "synthetic-not-a-live-token")
                .put("expires_local", System.currentTimeMillis() + 3_600_000))
            runBlocking {
                repo.completeLessonLocally("synthetic-refused-lesson")
                assertEquals("one completion is queued", 1, repo.queued())
                // The drain is expected to come back without throwing: a refusal is handled, not
                // raised into whatever screen happened to call sync.
                repo.sync()
                assertEquals("a refused completion must not stay in the queue", 0, repo.queued())
                val progress = repo.localProgress()
                val days = progress.optJSONArray("activity")!!.length()
                assertEquals("the day he did the work must still be counted", 1, days)
                assertEquals("and the streak with it", 1, progress.optInt("streak"))
            }
        } finally {
            server.shutdown()
        }
    }

    /**
     * The transition itself: he finishes signed out, then signs in, and the number does not move.
     *
     * The account's analytics answer here is deliberately behind - zero streak, no days - because
     * that is the moment that used to zero the count: the queue drains, the day leaves the queue, and
     * the account has not counted it yet. The day is still on the phone, so it is still counted.
     */
    @Test
    fun signingInAfterFinishingDoesNotZeroTheCount() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                val path = r.requestUrl!!.encodedPath
                val body = when {
                    path.contains("auth/v1/token") ->
                        """{"access_token":"synthetic-not-a-live-token","expires_in":3600,"user":{"id":"synthetic-first5"}}"""
                    path == "/analytics" -> """{"streak":0,"activity":[]}"""
                    path == "/today" -> """{"target_minutes":10,"actual_minutes":0,"activities":[]}"""
                    path == "/recommendations" -> """{"has_assessment":true,"lessons":[]}"""
                    path == "/learning-paths" -> """{"paths":[]}"""
                    path == "/lessons" -> "[]"
                    else -> null
                }
                return if (body == null) MockResponse().setResponseCode(503)
                else MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(body)
            }
        }
        server.start()
        try {
            val repo = Repository(context)
            repo.networkAvailable = { false }
            // The device keystore does not come back under the runner and the app's sign-in saves the
            // session through it, so the same plain stand-in the sign-in tests use keeps the app's
            // own login path intact.
            Repository::class.java.getDeclaredField("cipher").apply { isAccessible = true }.set(
                repo,
                object : SessionCipher() {
                    override fun encrypt(text: String): String = text
                    override fun decrypt(text: String): String = text
                },
            )
            WelcomePrefs.finish(context)
            val model = AppModel(repo)
            val deadline = System.currentTimeMillis() + 15_000
            while (System.currentTimeMillis() < deadline && !model.state.value.ready) {
                idle()
                Thread.sleep(20)
            }
            // One completion earned on this phone, in the state a learner leaves it in.
            runBlocking { repo.completeLessonLocally("synthetic-first5-lesson") }
            compose.setContent {
                val base by model.state.collectAsState()
                val s = base.copy(arabic = false, signedIn = base.signedIn)
                QEnglishTheme(dark = false, arabic = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Home(model, s, initialRoute = "today")
                    }
                }
            }
            compose.waitForIdle()
            compose.waitUntil(20_000) {
                idle()
                compose.onAllNodesWithTag("one-thing-count").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                "before signing in the phone's own count must be on screen: '${textOf("one-thing-count")}'",
                textOf("one-thing-count").contains("1 this week"),
            )
            // Sign in the way the app signs in, with the account's figures still behind.
            val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
            Repository::class.java.getDeclaredField("wire").apply { isAccessible = true }.set(repo, wire)
            Repository::class.java.getDeclaredField("auth").apply { isAccessible = true }.set(repo, wire)
            repo.networkAvailable = { true }
            compose.runOnUiThread { model.login("synthetic@example.test", "not-a-real-password") }
            compose.waitUntil(20_000) {
                idle()
                model.state.value.signedIn
            }
            // Watch the figure across the transition: it must exist and must not read zero.
            val seen = mutableListOf<String>()
            repeat(30) {
                Thread.sleep(40)
                compose.waitForIdle()
                idle()
                if (compose.onAllNodesWithTag("one-thing-count").fetchSemanticsNodes().isNotEmpty())
                    seen.add(textOf("one-thing-count"))
            }
            assertTrue("the count must not disappear after signing in: $seen", seen.isNotEmpty())
            assertTrue("the count must never read zero for a day he finished: $seen", seen.none { it.contains("0 this week") })
            assertTrue("the day he finished must still be counted after signing in: $seen", seen.any { it.contains("1 this week") })
        } finally {
            server.shutdown()
        }
    }

    /**
     * A completion that reached the account is counted by the account, on whatever day the account
     * recorded it - once.
     *
     * A queued completion carries the time it was sent, not the time he finished, so a lesson
     * finished late at night and sent the next morning can sit on two different dates on the two
     * sides. The phone's copy stops counting a lesson the account already records as completed, so
     * one lesson is one day either way.
     */
    @Test
    fun aCompletionTheAccountAlreadyHasIsNotCountedTwice() {
        val repo = Repository(context)
        fun set(k: String, v: Any) {
            Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(repo, v)
        }
        set("owner", "synthetic-first5-once")
        set("signedIn", true)
        val finishedAt = java.time.LocalDate.now().atTime(23, 30)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        runBlocking {
            // The phone finished it on one day...
            val lesson = JSONObject().put("id", "synthetic-once").put("completed", true)
                .put("completed_local_at", finishedAt)
            repo.saveCachedForTest("lessons/synthetic-once", lesson.toString())
            // ...and the account has it, recorded the next day, and its figures show that activity.
            val yesterday = java.time.LocalDate.now().minusDays(1).toString()
            repo.saveCachedForTest("analytics", JSONObject().put("streak", 1)
                .put("activity", org.json.JSONArray().put(JSONObject().put("date", yesterday).put("actions", 1))).toString())
            repo.saveCachedForTest("lessons", org.json.JSONArray().put(JSONObject().put("id", "synthetic-once").put("completed", true)).toString())
            val local = repo.localProgress()
            assertEquals(
                "a lesson the account already records must not also be counted from the phone",
                0,
                local.optJSONArray("activity")!!.length(),
            )
        }
    }
}
