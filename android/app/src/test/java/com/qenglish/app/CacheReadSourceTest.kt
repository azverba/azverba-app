package com.qenglish.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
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
 * A read that does not come from the server says why it did not, because the Learn screen decides
 * from that answer alone whether to say the progress could not be loaded.
 *
 * Three fallbacks used to share one boolean: no session yet, a signed-in fetch that failed, and the
 * copy packaged inside the app. A signed-out read is the ordinary first frame of a screen drawn
 * before the session is restored; calling it a failure is what printed "your progress could not be
 * loaded" over a library that had not failed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CacheReadSourceTest {
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository
    private lateinit var context: android.content.Context

    @Before
    fun start() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("learning.db")
        server = MockWebServer()
        server.start()
        repo = Repository(context)
        set("wire", Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java))
    }

    @After
    fun stop() {
        (Repository::class.java.getDeclaredField("db").apply { isAccessible = true }.get(repo) as LocalDb)
            .close()
        server.shutdown()
    }

    private fun set(name: String, value: Any) {
        Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
    }

    private fun answer(code: Int, body: String = "{\"detail\":\"Local test response\"}") {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    private fun signIn() {
        set("owner", "synthetic-read-source")
        set(
            "session",
            obj(
                "access_token" to "not-a-real-token",
                "expires_local" to (System.currentTimeMillis() + 3_600_000),
            ),
        )
        set("signedIn", true)
    }

    @Test
    fun aSignedOutReadIsTheCopyInsideTheAppAndNotAFailure() = runBlocking {
        val (body, source) = repo.cacheRead("lessons")
        assertEquals(Repository.ReadSource.SIGNED_OUT, source)
        assertFalse("a signed-out read asked nobody, so nothing failed", source.failed)
        assertEquals(224, JSONArray(body).length())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aSignedInFetchThatFailsIsAFailureAndStillServesTheCopyInsideTheApp() = runBlocking {
        signIn()
        answer(503)
        val (body, source) = repo.cacheRead("lessons")
        assertEquals(Repository.ReadSource.BUNDLED_COPY, source)
        assertTrue(source.failed)
        assertEquals(224, JSONArray(body).length())
    }

    @Test
    fun anAnswerFromTheServerIsNotAFailure() = runBlocking {
        signIn()
        answer(200, "[{\"id\":\"synthetic-lesson\",\"title\":\"The account's own lesson\"}]")
        val (body, source) = repo.cacheRead("lessons")
        assertEquals(Repository.ReadSource.SERVER, source)
        assertFalse(source.failed)
        assertEquals("synthetic-lesson", JSONArray(body).getJSONObject(0).s("id"))
    }

    @Test
    fun theSavedCopyAfterAFailedFetchIsAFailureToo() = runBlocking {
        signIn()
        answer(200, "[{\"id\":\"saved-lesson\"}]")
        assertEquals(Repository.ReadSource.SERVER, repo.cacheRead("lessons").second)
        answer(503)
        val (body, source) = repo.cacheRead("lessons")
        assertEquals(Repository.ReadSource.SAVED_COPY, source)
        assertTrue(source.failed)
        assertEquals("saved-lesson", JSONArray(body).getJSONObject(0).s("id"))
    }
}
