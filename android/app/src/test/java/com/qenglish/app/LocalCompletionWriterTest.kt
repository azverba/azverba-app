package com.qenglish.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The local completion writer stores the state it is given, exactly as given.
 *
 * Closing a lesson as needs-review on the phone used to be stored as a plain "complete", so the
 * phone held no needs_review at all and every later merge would have read that lesson as mastered.
 * These tests seed through the real writer - [Repository.completeLessonLocally] - and read the
 * stored row back, for both states, and check the two readers that must not break: the day counter
 * and the needs-review queue.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalCompletionWriterTest {
    private lateinit var repo: Repository
    private lateinit var context: android.content.Context

    @Before
    fun start() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("learning.db")
        repo = Repository(context)
        Repository::class.java.getDeclaredField("owner").apply { isAccessible = true }
            .set(repo, "synthetic-writer")
    }

    @After
    fun stop() {
        (Repository::class.java.getDeclaredField("db").apply { isAccessible = true }.get(repo) as LocalDb)
            .close()
    }

    private suspend fun seed(id: String) {
        repo.saveCachedForTest(
            "lessons/$id",
            JSONObject()
                .put("id", id)
                .put("title", "Lesson $id")
                .put("completion_state", "none")
                .put("completed", false)
                .toString(),
        )
    }

    private suspend fun stored(id: String): JSONObject =
        JSONObject(repo.cacheGet("lessons/$id").first)

    @Test
    fun needsReviewAndCompleteAreStoredExactlyAsPassed() = runBlocking {
        seed("synthetic-review")
        seed("synthetic-done")

        repo.completeLessonLocally("synthetic-review", "needs_review")
        repo.completeLessonLocally("synthetic-done", "complete")

        val review = stored("synthetic-review")
        assertEquals(
            "a lesson closed as needs-review must stay needs-review on the phone",
            "needs_review",
            review.s("completion_state"),
        )
        assertTrue(review.optBoolean("completed"))
        assertTrue(review.optLong("completed_local_at", 0L) > 0L)

        val done = stored("synthetic-done")
        assertEquals(
            "a plain completion must stay a plain completion",
            "complete",
            done.s("completion_state"),
        )
        assertTrue(done.optBoolean("completed"))
        assertTrue(done.optLong("completed_local_at", 0L) > 0L)

        assertEquals("both completions are queued for the account", 2, repo.queued())
    }

    @Test
    fun theDefaultStateIsStillComplete() = runBlocking {
        seed("synthetic-default")
        repo.completeLessonLocally("synthetic-default")
        assertEquals("complete", stored("synthetic-default").s("completion_state"))
    }

    @Test
    fun theCounterAndTheNeedsReviewQueueReadTheStoredStates() = runBlocking {
        seed("synthetic-review")
        seed("synthetic-done")
        repo.completeLessonLocally("synthetic-review", "needs_review")
        repo.completeLessonLocally("synthetic-done", "complete")

        // The counter: both finishes happened today, so the day counts both and the streak holds.
        val progress = repo.localProgress()
        val activity = progress.optJSONArray("activity")!!
        assertEquals(1, activity.length())
        assertEquals(
            "both of today's finishes must still be counted",
            2,
            activity.getJSONObject(0).optInt("actions"),
        )
        assertEquals(1, progress.optInt("streak"))

        // The needs-review queue: exactly the needs-review lesson, never the plain completion.
        val queue = NeedsReviewQueue.from(listOf(stored("synthetic-done"), stored("synthetic-review")))
        assertEquals(listOf("synthetic-review"), queue.map { it.s("id") })
        assertEquals(
            "Needs review — retry it above",
            moduleRowStateLabel(arabic = false, stored("synthetic-review")),
        )
        assertEquals(
            "Completed and saved",
            moduleRowStateLabel(arabic = false, stored("synthetic-done")),
        )
    }
}
