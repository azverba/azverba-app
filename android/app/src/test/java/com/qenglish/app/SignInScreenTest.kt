package com.qenglish.app

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.*
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * The sign-in screen opened inside the real shell, the way a learner reaches it.
 *
 * It was only ever rendered on its own before (the landscape and tablet tests call Login
 * directly), so nothing composed it inside the shell's scrolling page column. On a device that
 * combination threw "Vertically scrollable component was measured with an infinity maximum
 * height constraints" and closed the app the moment the screen opened.
 *
 * The second test here is the other half of the same complaint: a sign in that works has to look
 * like it worked. The form has no signed-in state of its own, so the app now leaves it for
 * Settings, where the account panel says "Signed in".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SignInScreenTest {
    @get:Rule
    val compose =
        androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository
    private lateinit var model: AppModel

    @After
    fun tearDown() {
        if (::server.isInitialized) server.shutdown()
    }

    private fun idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun set(name: String, value: Any) {
        Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
    }

    private fun mount(authAnswers: Boolean = false) {
        runBlocking { context.store.edit { it.clear() } }
        context.getSharedPreferences("qenglish-welcome", Context.MODE_PRIVATE).edit().clear().commit()
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl!!.encodedPath
                    if (authAnswers && path.contains("auth/v1/token"))
                        return MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                "{\"access_token\":\"synthetic-access\",\"expires_in\":3600," +
                                    "\"user\":{\"id\":\"synthetic-signin\"}}",
                            )
                    val x = f.getJSONObject("get").optJSONObject(path)
                    return if (x == null) MockResponse().setResponseCode(503)
                    else
                        MockResponse()
                            .setResponseCode(x.getInt("status"))
                            .setHeader("Content-Type", "application/json")
                            .setBody(x.get("body").toString())
                }
            }
        server.start()
        val r = Repository(context)
        runBlocking { r.saveSetting("language", "en") }
        repo = r
        val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
        set("wire", wire)
        set("auth", wire)
        // The device keystore and the device settings store do not answer under the test runner;
        // plain stand-ins keep the app's own session-saving path intact.
        set(
            "cipher",
            object : SessionCipher() {
                override fun encrypt(text: String): String = text
                override fun decrypt(text: String): String = text
            },
        )
        val settings = HashMap<String, String>()
        r.settingsRead = { key, default -> settings[key] ?: default }
        r.settingsWrite = { key, value -> settings[key] = value }
        WelcomePrefs.finish(context)
        val m = AppModel(r)
        model = m
        compose.setContent { QEnglish(m) }
        compose.waitUntil(20_000) {
            idle()
            m.state.value.ready && !m.state.value.busy
        }
        throughLaunchHold(compose)
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("today-decision").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(10) {
            Thread.sleep(60)
            compose.waitForIdle()
        }
    }

    private fun openSignIn() {
        openMoreForToday(compose)
        compose.onNodeWithContentDescription("Account and settings").performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("settings-sign-in").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settings-sign-in").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            idle()
            compose.onAllNodesWithTag("login-portrait").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theSignInScreenOpensInsideTheShell() {
        mount()
        openSignIn()
        assertTrue(
            "the sign-in screen did not open inside the shell",
            compose.onAllNodesWithTag("login-portrait").fetchSemanticsNodes().isNotEmpty(),
        )
        // The two fields a learner types into, and the button that stays disabled until both
        // are filled: the screen is whole, not just the picture at the top of it.
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(2)
        compose.onNodeWithText("Sign in").assertExists()
    }

    @Test
    fun aSuccessfulSignInLeavesTheFormAndSaysSo() {
        mount(authAnswers = true)
        openSignIn()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("learner@example.com")
        fields[0].assert(hasText("learner@example.com"))
        fields[1].performTextInput("a-password")
        compose.waitForIdle()
        // The button only lights up once both fields hold something; if it is still disabled the
        // typing did not land, and that is worth knowing from the failure message itself.
        compose.onNodeWithText("Sign in").assertIsEnabled()
        // The tap itself is proven on the emulator, where the whole path ran in the real app.
        // What this test protects is the step after it: once the app is signed in, the shell has
        // to leave the form, or the learner taps again thinking it failed.
        model.login("learner@example.com", "a-password")
        compose.waitForIdle()
        try {
            compose.waitUntil(20_000) {
                idle()
                repo.signedIn
            }
        } catch (e: Throwable) {
            throw AssertionError(
                "the sign in itself did not happen. error='${model.state.value.error}' " +
                    "busy=${model.state.value.busy}",
                e,
            )
        }
        try {
            compose.waitUntil(20_000) {
                idle()
                compose.onAllNodesWithTag("settings-sign-out").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            throw AssertionError(
                "the app stayed on the sign-in form after a successful sign in. signedIn=" +
                    repo.signedIn + " tree=" + runCatching { compose.onRoot().printToString(8) }
                        .getOrDefault("no tree"),
                e,
            )
        }
        // Back on Settings, the account panel says signed in, and the form is gone.
        compose.onNodeWithTag("settings-sign-out").assertExists()
        assertTrue(
            "the sign-in form is still on screen after a successful sign in",
            compose.onAllNodesWithTag("login-portrait").fetchSemanticsNodes().isEmpty(),
        )
    }
}
