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
     * After a learner signs in mid-screen, the library asks the account's endpoints and draws what
     * comes back, without leaving the screen.
     *
     * The old version of this test could not answer that question. It counted requests on the test
     * server, but only `auth` was pointed at that server: the repository's own `wire` still pointed
     * at the deployed API, so the sign-in POST was counted and the reload the app then made went
     * somewhere the counter could not see. `requests=1 before=1` was that blind spot, not the app
     * keeping a stale copy. The app does reload - `Lessons` has `LaunchedEffect(s.signedIn) { load() }`
     * and `cacheGet` calls the server whenever `signedIn` is true - so this is the reload asserted
     * the way the app actually performs it.
     */
    @Test
    fun theLibraryAsksTheServerAgainAfterASignIn() {
        // The repository's data calls go to the test server too, so "did the screen ask again" is a
        // question this test can answer.
        set("wire", wire)
        // CopyOnWrite: the mock server adds from its own thread while assertions iterate.
        val paths = java.util.concurrent.CopyOnWriteArrayList<String>()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    val path = r.requestUrl!!.encodedPath
                    paths.add(path)
                    return when {
                        path.contains("auth/v1/token") ->
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody(
                                    "{\"access_token\":\"synthetic-not-a-live-token\",\"expires_in\":3600," +
                                        "\"user\":{\"id\":\"synthetic-learn-copy\"}}",
                                )
                        path == "/lessons" ->
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody(
                                    """[{"id":"synthetic-lesson","title":"The account's own lesson",
                                    "title_ar":"","cefr":"B1","minutes":10,"path":"","module_title":"Account module",
                                    "objective":"Drawn from the account, not from the bundle.","objective_ar":"",
                                    "completed":false,"module_final":false,"progress_unavailable":false,
                                    "completion_state":"not_started"}]""",
                                )
                        path == "/learning-paths" ->
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"paths":[]}""")
                        path == "/recommendations" ->
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"has_assessment":false,"lessons":[]}""")
                        else ->
                            MockResponse()
                                .setResponseCode(503)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"detail":"synthetic outage"}""")
                    }
                }
            }
        showLearn(deviceHasNetwork = true, signedInNow = false, direct = true)
        compose.waitForIdle()
        // Signed out there is no account to read, so the account's endpoints are not called at all.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(
            "signed out the screen must not call the account's endpoints: $paths",
            paths.none { it == "/lessons" || it == "/recommendations" },
        )
        compose.runOnUiThread { model.login("synthetic@example.test", "not-a-real-password") }
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            model.state.value.signedIn
        }
        // The reload, on the same screen: the account's lessons are asked for and the answer is drawn.
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            paths.contains("/lessons")
        }
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            paths.contains("/recommendations")
        }
        // The screen redrew from the account's answer rather than the copy it already had: the
        // diagnostic panel only exists when a recommendation came back, and signed out there was
        // none.
        waitForText("Start with your diagnostic")
        assertEquals(0, count("could not be loaded just now"))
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
        // CopyOnWrite: count iterates while the mock server adds from its own thread; a
        // synchronizedList only locks single operations, so that iteration raced and threw
        // ConcurrentModificationException on the merged main run.
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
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

    /**
     * A refresh that fails while this phone already holds a saved copy. The screen still says the
     * progress could not be loaded, and it names the copy the learner is looking at: the saved one,
     * not the one built into the app. The sentence said "the copy built into the app" for both
     * fallbacks, which described a state the screen was not in.
     */
    @Test
    fun aFailedRefreshNamesTheCopyThatIsOnScreen() {
        val fixtures = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        var failing = false
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    val path = r.requestUrl!!.encodedPath
                    val body = fixtures.getJSONObject("get").optJSONObject(path)?.opt("body")
                    return if (body != null && !failing) {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(body.toString())
                    } else {
                        MockResponse()
                            .setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("{\"detail\":\"synthetic outage\"}")
                    }
                }
            }
        showLearn(deviceHasNetwork = true, direct = true)
        // The account answered, so nothing is reported and the answer is saved on this phone.
        waitForText("Your next step")
        assertEquals(0, count("could not be loaded just now"))
        failing = true
        compose.onNodeWithText("Refresh").performScrollTo().performClick()
        waitForText("could not be loaded just now")
        assertEquals(
            "a failed refresh reports once",
            1,
            count("could not be loaded just now"),
        )
        assertEquals(1, count("copy saved on this phone"))
        assertEquals(0, count("copy built into the app"))
    }

    /**
     * The lessons came from the account and the learning paths did not. The screen may say the
     * progress could not be loaded, but it may not describe the lessons below as a copy: those are
     * the account's own answer, and the sentence is about the lessons.
     */
    @Test
    fun aFailedPathReadDoesNotDescribeTheLessons() {
        val fixtures = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    val path = r.requestUrl!!.encodedPath
                    val body = fixtures.getJSONObject("get").optJSONObject(path)?.opt("body")
                    return if (path == "/lessons" && body != null) {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(body.toString())
                    } else {
                        MockResponse()
                            .setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("{\"detail\":\"synthetic outage\"}")
                    }
                }
            }
        showLearn(deviceHasNetwork = true, direct = true)
        waitForText("could not be loaded just now")
        assertEquals(1, count("could not be loaded just now"))
        assertEquals(
            "the lessons are the account's answer, so the sentence must not call them a copy",
            0,
            count("The lessons below"),
        )
        assertEquals(0, count("copy built into the app"))
        assertEquals(0, count("copy saved on this phone"))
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
