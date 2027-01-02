package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** The retry queue is exactly the lessons the account closed as needs-review. */
class NeedsReviewQueueTest {

    private fun lesson(id: String, state: String, unavailable: Boolean = false) =
        JSONObject()
            .put("id", id)
            .put("title", "Lesson $id")
            .put("completion_state", state)
            .put("progress_unavailable", unavailable)

    @Test
    fun onlyNeedsReviewLessonsAreQueuedInLibraryOrder() {
        val items =
            JSONArray(
                listOf(
                    lesson("done", "complete"),
                    lesson("retry-b", "needs_review"),
                    lesson("fresh", "not_started"),
                    lesson("retry-a", "needs_review"),
                ),
            )
        assertEquals(listOf("retry-b", "retry-a"), NeedsReviewQueue.from(items).map { it.s("id") })
    }

    @Test
    fun unreadableProgressAndMissingIdsAreNotGuessedAt() {
        val items =
            JSONArray(
                listOf(
                    lesson("unknown", "needs_review", unavailable = true),
                    lesson("", "needs_review"),
                    lesson("retry", "needs_review"),
                ),
            )
        assertEquals(listOf("retry"), NeedsReviewQueue.from(items).map { it.s("id") })
    }

    @Test
    fun anEmptyLibraryHasAnEmptyQueue() {
        assertEquals(emptyList<String>(), NeedsReviewQueue.from(JSONArray()).map { it.s("id") })
    }
}
