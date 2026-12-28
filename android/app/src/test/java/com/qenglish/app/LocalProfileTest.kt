package com.qenglish.app

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit

/**
 * The account is optional. These tests are about the storage side of that promise: a fresh install
 * works with no account at all, an install that is already signed in keeps its data through the
 * upgrade, and signing out never deletes what he did on this phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalProfileTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var server: MockWebServer? = null

    private fun reset() {
        runBlocking { context.store.edit { it.clear() } }
        val db = Room.databaseBuilder(context, LocalDb::class.java, "learning.db").build()
        runBlocking { db.dao().clearCache(); db.dao().clearPending() }
        db.close()
    }

    private fun authServer(): MockWebServer {
        val s = MockWebServer()
        s.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                        .setBody(
                            org.json.JSONObject()
                                .put("access_token", "synthetic-not-a-live-token")
                                .put("refresh_token", "synthetic-refresh")
                                .put("expires_in", 3600)
                                .put("user", org.json.JSONObject().put("id", "acct-1"))
                                .toString(),
                        )
            }
        s.start()
        return s
    }

    /**
     * The real cipher uses the Android keystore, which this test JVM has no provider for. The
     * session format is the only thing stood in for; everything else is the real repository.
     */
    private class PlainCipher : SessionCipher() {
        override fun encrypt(text: String): String =
            "plain:" + android.util.Base64.encodeToString(text.toByteArray(), android.util.Base64.NO_WRAP)

        override fun decrypt(text: String): String =
            String(android.util.Base64.decode(text.removePrefix("plain:"), android.util.Base64.NO_WRAP))
    }

    private fun repository(): Repository {
        val r = Repository(context)
        Repository::class.java.getDeclaredField("cipher").apply { isAccessible = true }.set(r, PlainCipher())
        return r
    }

    private fun signIn(repo: Repository): Repository {
        val s = authServer()
        server = s
        val auth = Retrofit.Builder().baseUrl(s.url("/")).build().create(Wire::class.java)
        Repository::class.java.getDeclaredField("auth").apply { isAccessible = true }.set(repo, auth)
        runBlocking { repo.login("learner@example.com", "synthetic-password") }
        return repo
    }

    @Before fun setUp() = reset()

    @After fun tearDown() {
        reset()
        server?.shutdown()
    }

    @Test
    fun aFreshInstallWorksOnThePhoneWithNoAccount() {
        val repo = repository()
        assertFalse(runBlocking { repo.restore() })
        assertFalse(repo.signedIn)
        assertTrue("owner should be this phone's own profile, was ${repo.owner}", repo.owner.startsWith("local-"))
        // Work is saved against the phone profile and survives a restart.
        runBlocking { repo.draft("mock/v1", "kept on this phone") }
        val again = repository()
        assertFalse(runBlocking { again.restore() })
        assertEquals(repo.owner, again.owner)
        assertEquals("kept on this phone", runBlocking { again.draft("mock/v1") })
        // No account call is attempted behind his back.
        val failed =
            runCatching { runBlocking { again.get("me/profile") } }.exceptionOrNull()
        assertTrue("expected SignedOut, got $failed", failed is SignedOut)
        // Bundled lessons still open.
        val lessons = runBlocking { again.cacheGet("lessons") }
        assertTrue(lessons.first.length > 10)
    }

    @Test
    fun anInstallThatIsAlreadySignedInKeepsItsDataThroughTheUpgrade() {
        val first = signIn(repository())
        assertTrue(first.signedIn)
        assertEquals("acct-1", first.owner)
        runBlocking {
            first.draft("interview:open-iqc", "my own answer")
            first.draft("mywords/v1", "{\"entries\":[]}")
        }
        // The upgrade: the app process starts again.
        val upgraded = repository()
        assertTrue(runBlocking { upgraded.restore() })
        assertTrue(upgraded.signedIn)
        assertEquals("acct-1", upgraded.owner)
        assertEquals("my own answer", runBlocking { upgraded.draft("interview:open-iqc") })
        assertEquals("{\"entries\":[]}", runBlocking { upgraded.draft("mywords/v1") })
    }

    @Test
    fun signingOutKeepsTheWorkThisPhoneAlreadyHas() {
        val repo = signIn(repository())
        runBlocking { repo.draft("mock/v1", "session answer") }
        runBlocking { repo.logout() }
        assertFalse(repo.signedIn)
        assertTrue(repo.owner.startsWith("local-"))
        // The account's work was copied into the phone profile, not dropped.
        assertEquals("session answer", runBlocking { repo.draft("mock/v1") })
        // And it is still there after a restart, with no session to restore.
        val again = repository()
        assertFalse(runBlocking { again.restore() })
        assertEquals("session answer", runBlocking { again.draft("mock/v1") })
        // Language and theme are device settings, untouched by signing out.
        runBlocking { again.saveSetting("language", "ar") }
        runBlocking { again.logout() }
        assertEquals("ar", runBlocking { again.setting("language") })
    }
}
