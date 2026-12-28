package com.qenglish.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit

/**
 * A refresh token the server has revoked.
 *
 * This is what happened to the learner on 22 December: his old refresh token was revoked, the app
 * kept it, and every screen showed the server's own sentence - "Invalid Refresh Token: Already
 * Used" - with no way out. The session now ends cleanly instead, his work on the phone stays, and
 * he is told once to sign in again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SessionExpiryTest {
    private val server = MockWebServer()
    private lateinit var repo: Repository
    private lateinit var wire: Wire
    private lateinit var model: AppModel

    private fun set(name: String, value: Any) {
        Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
    }

    @Before
    fun start() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(r: RecordedRequest): MockResponse {
                    if (r.requestUrl!!.encodedPath.contains("auth/v1/token"))
                        return MockResponse()
                            .setResponseCode(400)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                "{\"code\":400,\"error_code\":\"refresh_token_already_used\"," +
                                    "\"msg\":\"Invalid Refresh Token: Already Used\"}",
                            )
                    return MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"ok\":true}")
                }
            }
        server.start()
        val context = ApplicationProvider.getApplicationContext<Context>()
        repo = Repository(context)
        wire =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(okhttp3.OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build())
                .build()
                .create(Wire::class.java)
        set("wire", wire)
        set("auth", wire)
        // The keystore does not answer under the test runner; a plain stand-in keeps the app's
        // own session-saving path intact.
        set(
            "cipher",
            object : SessionCipher() {
                override fun encrypt(text: String): String = text
                override fun decrypt(text: String): String = text
            },
        )
        val settings = HashMap<String, String>()
        repo.settingsRead = { key, default -> settings[key] ?: default }
        repo.settingsWrite = { key, value -> settings[key] = value }
        repo.coldStartBudgetMs = 600L
        repo.coldStartAttemptMs = 200L
        model = AppModel(repo)
    }

    @After
    fun stop() = server.shutdown()

    /** A session the app believes in, whose access token expired a moment ago. */
    private fun expiredSession(owner: String = "synthetic-revoked") {
        set("owner", owner)
        set(
            "session",
            JSONObject()
                .put("access_token", "synthetic-expired")
                .put("refresh_token", "synthetic-revoked-refresh")
                .put("expires_local", System.currentTimeMillis() - 1_000),
        )
        set("signedIn", true)
    }

    private fun cacheRow(owner: String, path: String, body: String) {
        val dao =
            Repository::class.java.getDeclaredField("dao").apply { isAccessible = true }.get(repo)
                as LocalDao
        runBlocking { dao.save(Cached(owner, path, body)) }
    }

    @Test
    fun aRevokedRefreshTokenEndsTheSessionAndKeepsHisWork() {
        expiredSession()
        cacheRow("synthetic-revoked", "/me/profile", "{\"display_name\":\"kept\"}")

        val thrown = runCatching { runBlocking { repo.get("/me/profile") } }.exceptionOrNull()

        assertTrue("expected SessionExpired, got $thrown", thrown is SessionExpired)
        assertFalse("the dead session must not stay signed in", repo.signedIn)
        assertEquals("the dead token must be gone from the phone", "", runBlocking { repo.setting("session") })
        // What he did on this phone is still his, now under the local profile.
        val after = runBlocking { repo.cacheGet("/me/profile") }
        assertEquals("{\"display_name\":\"kept\"}", after.first)
    }

    @Test
    fun theAppSaysItOnceInsteadOfRepeatingTheServerSentence() {
        expiredSession()
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && !model.state.value.ready) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        expiredSession()
        cacheRow("synthetic-revoked", "/me/profile", "{\"display_name\":\"kept\"}")

        model.launch { repo.get("/me/profile") }
        val done = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < done && model.state.value.busy) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        repeat(20) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }

        val state = model.state.value
        assertEquals("no raw server sentence on screen", "", state.error)
        assertFalse(state.signedIn)
        assertTrue(
            "he should be told once to sign in again, got '${state.note}'",
            state.note == "Your session ended. Sign in again to sync.",
        )
    }
}
