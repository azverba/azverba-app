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
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("one-thing-count").fetchSemanticsNodes().isNotEmpty()
        }
        val todayCount = textOf("one-thing-count")
        assertTrue("Today must show the completion he just made: '$todayCount'", todayCount.contains("1 this week"))
        shot("5-today-after-finishing")
    }
}
