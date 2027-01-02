package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * A screen may not describe the learner's account before it knows what the account is.
 *
 * Every defect found on his phone had this shape: a screen read a boolean that starts false,
 * decided the learner had no account, and rendered signed-out or packaged copy - "Today's
 * decision: no account needed" to a signed-in learner, the packaged course on Learn. While the
 * session is being restored the only honest thing on screen is that it is being restored.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SessionRestoreTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val fixtures: JSONObject by lazy {
        JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
    }
    private val server = MockWebServer()
    private lateinit var model: AppModel
    private lateinit var repo: Repository

    @Before
    fun start() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    val path = r.requestUrl!!.encodedPath
                    val section = if (r.method == "GET") "get" else "post"
                    val value = fixtures.getJSONObject(section).optJSONObject(path)
                    return if (value != null)
                        MockResponse()
                            .setResponseCode(value.getInt("status"))
                            .setHeader("Content-Type", "application/json")
                            .setBody(value.get("body").toString())
                    else MockResponse().setResponseCode(503).setBody("{}")
                }
            }
        server.start()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        repo = Repository(context)
        val wire =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(okhttp3.OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build())
                .build()
                .create(Wire::class.java)
        model = AppModel(repo)
        fun set(name: String, value: Any) {
            Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
        }
        set("wire", wire)
        set("auth", wire)
        set("owner", "synthetic-session-learner")
        set(
            "session",
            JSONObject()
                .put("access_token", "synthetic-not-a-live-token")
                .put("expires_local", System.currentTimeMillis() + 3_600_000),
        )
        set("signedIn", true)
    }

    @After
    fun stop() = server.shutdown()

    private fun count(text: String): Int =
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    @Test
    fun todayNeverTellsASignedInLearnerHeHasNoAccount() {
        var state by mutableStateOf(AppState(ready = false, signedIn = true))
        compose.setContent {
            QEnglishTheme(dark = false, arabic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Home(model, state, initialRoute = "today")
                }
            }
        }
        compose.waitForIdle()
        // While restoring: a neutral line, and nothing about the account.
        compose.onNodeWithTag("session-restoring").assertExists()
        assertEquals(0, count("no account needed"))
        assertEquals(0, count("Today's decision"))

        // Resolved as signed in: the account copy appears and the waiting line goes.
        state = state.copy(ready = true)
        compose.waitForIdle()
        compose.awaitCondition(30_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("session-restoring").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(0, count("no account needed"))
    }

    @Test
    fun learnNeverShowsThePackagedCopyWhileTheSessionIsRestoring() {
        var state by mutableStateOf(AppState(ready = false, signedIn = true))
        compose.setContent {
            QEnglishTheme(dark = false, arabic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Home(model, state, initialRoute = "learn")
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("session-restoring").assertExists()
        assertEquals(0, count("Your learning library"))

        state = state.copy(ready = true)
        compose.waitForIdle()
        compose.awaitCondition(30_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("session-restoring").fetchSemanticsNodes().isEmpty()
        }
        compose.awaitCondition(30_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("Your learning library", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
