package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.assertEquals
import org.junit.Ignore
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * The Learn screen has two different failures that used to read the same: the learner is offline,
 * and the learner is online while the server does not answer. Both fall back to the copy built into
 * the app, and the old screen called both "offline" - once per band, once per module, once per
 * lesson card. This holds the screen to saying the right one, once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LearnProgressCopyTest {
    @get:Rule
    val compose =
        androidx.compose.ui.test.junit4.createAndroidComposeRule<
            androidx.activity.ComponentActivity
        >()
    private val server = MockWebServer()
    private lateinit var model: AppModel
    private lateinit var repo: Repository
    private lateinit var wire: Wire
    private lateinit var signedInState: MutableState<Boolean>

    @Before
    fun start() {
        // Every request fails: the server is up (the device has a network) and does not answer.
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    // The app's own sign-in call is answered; every other call keeps failing, so
                    // "did the screen ask again" stays a real question.
                    if (r.requestUrl!!.encodedPath.contains("auth/v1/token"))
                        return MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                "{\"access_token\":\"synthetic-not-a-live-token\",\"expires_in\":3600," +
                                    "\"user\":{\"id\":\"synthetic-learn-copy\"}}",
                            )
                    return MockResponse()
                        .setResponseCode(503)
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"detail\":\"synthetic outage\"}")
                }
            }
        server.start()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        repo = Repository(context)
        wire =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(okhttp3.OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build())
                .build()
                .create(Wire::class.java)
        set("auth", wire)
        // The device keystore does not come back under the test runner, and signing in saves the
        // session through it, so the app's own sign-in would hang halfway. SessionCipher is open
        // for exactly this: a plain stand-in keeps the app's own sign-in path intact.
        set(
            "cipher",
            object : SessionCipher() {
                override fun encrypt(text: String): String = text
                override fun decrypt(text: String): String = text
            },
        )
        // The device's settings store is created per application instance, and a second one on the
        // same file waits for the first one's lock: signing in writes the session through it and
        // would never come back. An in-memory store answers at once.
        val settings = HashMap<String, String>()
        repo.settingsRead = { key, default -> settings[key] ?: default }
        repo.settingsWrite = { key, value -> settings[key] = value }
        // The cold-start loop would otherwise spend its whole real-time budget on a 5xx.
        repo.coldStartBudgetMs = 600L
        repo.coldStartAttemptMs = 200L
        model = AppModel(repo)
    }

    @After
    fun stop() = server.shutdown()

    private fun set(name: String, value: Any) {
        Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
    }

    /** Signed in on the repo the model already holds: the library is an account screen. */
    private fun signIn() {
        set("wire", wire)
        set("auth", wire)
        set("owner", "synthetic-learn-copy")
        set(
            "session",
            JSONObject()
                .put("access_token", "synthetic-not-a-live-token")
                .put("expires_local", System.currentTimeMillis() + 3_600_000),
        )
        set("signedIn", true)
    }

    private fun showLearn(
        deviceHasNetwork: Boolean,
        signedInNow: Boolean = true,
        direct: Boolean = false,
        onOpen: (String, String) -> Unit = { _, _ -> },
    ) {
        // The model's restore signs out first and then reads the device's saved session. A
        // sign-in written before it lands is wiped by it, and the screen then correctly draws
        // nothing for a learner it cannot see.
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && !model.state.value.ready) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        // Signed out here means signed out in the repo too, not only in the state the screen reads.
        // A repo that is already signed in makes the first frame behave like a signed-in learner,
        // and then "signing in" has nothing left to ask the server for.
        if (signedInNow) signIn()
        repo.networkAvailable = { deviceHasNetwork }
        signedInState = mutableStateOf(signedInNow)
        compose.setContent {
            val base by model.state.collectAsState()
            val s = base.copy(arabic = false, signedIn = signedInState.value || base.signedIn)
            QEnglishTheme(dark = false, arabic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (direct) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                            Lessons(model, s, onOpen, showVocabulary = false)
                        }
                    } else {
                        Home(model, s, initialRoute = "learn")
                    }
                }
            }
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(30_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun count(text: String): Int =
        compose.onAllNodesWithText(text, substring = true, ignoreCase = true)
            .fetchSemanticsNodes()
            .size

    @Test
    fun onlineWithAFailedFetchDoesNotClaimToBeOffline() {
        showLearn(deviceHasNetwork = true)
        waitForText("Your progress could not be loaded just now")
        compose.onNodeWithText("Your progress could not be loaded just now", substring = true)
            .assertExists()
        // One sentence for the screen, not one per band, module or lesson.
        assertEquals(1, count("could not be loaded just now"))
        // And nothing on the screen calls the learner offline while they are online.
        assertEquals(0, count("unavailable offline"))
        assertEquals(0, count("You are offline"))
    }

    /**
     * What this was meant to prove: after a learner signs in mid-screen, the library asks the
     * server again instead of keeping the copy it already had on screen.
     *
     * Unannotated from 2026-12-22 until 2026-12-30, so it never ran: the app's own sign-in could
     * not complete inside this test runner. It receives the token from the test server and then
     * suspends with no error and the app still busy. The keystore and the settings store were both
     * replaced with stand-ins and it still suspends, so the blocker looked deeper in the runner
     * than the seams a test can replace. The waits below now idle the main looper on every turn,
     * which is the other candidate for the hang, so the test is annotated again and runs. If it
     * fails, the failure is the answer: it is left in place either way, because a test that never
     * executes is a hole and this is the only thing that measures the reload.
     *
     * This is not evidence that the product fails. What is verified instead: on 22 December a real
     * browser signed in to the deployed app, the app called /recommendations, and the learner's
     * plan and next step rendered.
     *
     * Substitute check, until this is automated: whenever this screen or the sign-in flow
     * changes, a person signs in on the deployed app and confirms the library updates without
     * navigating away. That behaviour is covered by hand, not by CI, and this skip is not a green.
     */
    /**
     * The app's own sign-in runs on the app's coroutine and posts its result back to the main
     * looper. Waiting on `model.state` without pumping that looper is a deadlock: the condition can
     * never become true because the thread that would make it true is the one waiting. That is what
     * hung this test, not the product. The waits below idle the looper on every turn, the way
     * SignInScreenTest does, so the sign-in lands and the test measures what it was written for.
     */
    @Test
    fun theLibraryLoadsAgainWhenTheLearnerSignsIn() {
        // A first run can compose the screen before the session is restored; the copy built into
        // the app must not be what the learner is left with once the account is there.
        // Mounted directly, the way the offline reading test mounts its screen: the shell around
        // it has its own route and session state, and this test is about the library's own reload.
        showLearn(deviceHasNetwork = true, signedInNow = false, direct = true)
        compose.waitForIdle()
        // Signed in the way the app signs in, not by writing the repo's fields: the same call the
        // sign-in screen makes, so the same state and the same owner land as they do in the app.
        compose.runOnUiThread { model.login("synthetic@example.test", "not-a-real-password") }
        try {
            compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            model.state.value.signedIn
        }
        } catch (e: Throwable) {
            throw AssertionError(
                "AWAIT-FAIL sign-in-never-landed requests=" + server.requestCount +
                    " error=" + model.state.value.error + " busy=" + model.state.value.busy +
                    " repo=" + repo.signedIn,
                e,
            )
        }
        val before = server.requestCount
        try {
            compose.waitUntil(20_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                server.requestCount > before
            }
        } catch (e: Throwable) {
            throw AssertionError(
                "AWAIT-FAIL wanted=one-more-server-request signedIn=" + repo.signedIn +
                    " requests=" + server.requestCount + " before=" + before +
                    " stateFlag=" + signedInState.value + " session=" + model.state.value.session +
                    " stateSignedIn=" + model.state.value.signedIn +
                    " libraryOnScreen=" + (count("Your learning library") > 0) + " tree=" +
                    runCatching { compose.onRoot().printToString(8) }.getOrDefault("no tree"),
                e,
            )
        }
        assertTrue(
            "signing in must ask the server again, not keep the packaged copy",
            server.requestCount > before,
        )
    }

    /**
     * A learner who already has a recommendation saved on this phone opens Learn. The saved copy is
     * drawn and a refresh runs behind it, which is the healthy path - and it used to be recorded as
     * a progress failure, so the screen said the progress could not be loaded over a library that
     * had loaded fine. Nothing may report a failure here, and the saved next step must still open
     * its lesson.
     */
    @Test
    fun successfulProgressLoadOpensALessonWithoutTheFailureNotice() {
        val fixtures = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    val path = r.requestUrl!!.encodedPath
                    calls.add(path)
                    val body = fixtures.getJSONObject("get").optJSONObject(path)?.opt("body")
                    return if (body != null) {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(body.toString())
                    } else {
                        MockResponse()
                            .setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("{\"detail\":\"synthetic unconfigured route\"}")
                    }
                }
            }
        var opened = ""
        showLearn(deviceHasNetwork = true, direct = true) { route, id -> opened = "$route/$id" }
        waitForText("Your next step")
        assertEquals(
            "a successful load must not report a progress failure",
            0,
            count("could not be loaded just now"),
        )
        // Refresh is the same healthy path with a saved copy already on the phone: the saved
        // recommendation is drawn and the refresh runs behind it.
        val before = calls.count { it == "/recommendations" }
        compose.onNodeWithText("Refresh").performScrollTo().performClick()
        compose.waitUntil(30_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            calls.count { it == "/recommendations" } > before
        }
        val settle = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < settle && model.state.value.busy) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        compose.waitForIdle()
        assertEquals(
            "a saved recommendation drawn during a refresh is not a progress failure",
            0,
            count("could not be loaded just now"),
        )
        assertEquals(0, count("unavailable offline"))
        // The saved next step still opens its lesson.
        compose.onNodeWithText("Start here").performScrollTo().performClick()
        assertTrue(
            "Start here must open the recommended lesson, got '$opened'",
            opened.startsWith("lesson/") && opened.removePrefix("lesson/").isNotBlank(),
        )
    }

    @Test
    fun genuinelyOfflineSaysOfflineOnce() {
        showLearn(deviceHasNetwork = false)
        waitForText("You are offline")
        assertEquals(1, count("You are offline"))
        assertEquals(0, count("could not be loaded just now"))
        assertEquals(0, count("unavailable offline"))
    }
}
