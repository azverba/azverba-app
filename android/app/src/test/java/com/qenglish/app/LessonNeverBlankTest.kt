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
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * The lesson screen used to draw nothing at all while it loaded, which on a phone in dark mode is a
 * black screen with no way to tell whether the app was working or stuck. It must always draw
 * something: the lesson itself when the copy is here, a spinner while it is on its way, and a
 * sentence when it cannot open at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LessonNeverBlankTest {
    @get:Rule
    val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun model(): AppModel {
        context.deleteDatabase("learning.db")
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setResponseCode(503).setBody("{\"detail\":\"Synthetic offline test\"}")
        }
        server.start()
        val repo = Repository(context)
        fun set(name: String, value: Any) {
            Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
        }
        set("wire", Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java))
        set("owner", "synthetic-never-blank")
        set("session", obj("access_token" to "not-a-live-token", "expires_local" to (System.currentTimeMillis() + 3_600_000)))
        val m = AppModel(repo)
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && !m.state.value.ready) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        return m
    }

    private fun show(m: AppModel, id: String) {
        compose.setContent {
            QEnglishTheme(arabic = false, dark = false) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                    Lesson(m, AppState(ready = true), id)
                }
            }
        }
    }

    @Test
    fun aLessonThatCannotOpenSaysSoInsteadOfDrawingNothing() {
        val m = model()
        // An id the packaged course does not hold and a server that answers 503: there is nothing to
        // draw, and the screen still has to say something rather than leave the learner on a blank
        // page wondering whether the tap worked.
        show(m, "00000000-0000-4000-8000-000000000000")
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("This lesson could not be opened. Check the connection and try again.")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("This lesson could not be opened. Check the connection and try again.").assertExists()
    }

    @Test
    fun aLessonOnThePhoneOpensWithNoServer() {
        val m = model()
        val bundle = JSONObject(context.assets.open("offline_course05.json").bufferedReader().use { it.readText() })
        val lesson = bundle.a("catalog").objects().first()
        show(m, lesson.s("id"))
        // The copy that ships inside the app is enough: no server, and the lesson is on the screen.
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithText(lesson.s("title")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(lesson.s("title")).assertExists()
    }
}
