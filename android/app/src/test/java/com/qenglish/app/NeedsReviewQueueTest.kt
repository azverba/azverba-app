package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The retry queue is exactly the lessons the account closed as needs-review. Fixtures use the
 * completion states the backend actually sends: needs_review, completed and none.
 */
class NeedsReviewQueueTest {

    private fun lesson(
        id: String,
        state: String,
        unavailable: Boolean = false,
        path: String = "beginner",
        moduleFinal: Boolean = false,
    ) =
        JSONObject()
            .put("id", id)
            .put("title", "Lesson $id")
            .put("completion_state", state)
            .put("completed", state == "completed")
            .put("progress_unavailable", unavailable)
            .put("path", path)
            .put("module_final", moduleFinal)
            .put("cefr", if (moduleFinal) "" else "B1")
            .put("minutes", if (moduleFinal) 0 else 12)

    @Test
    fun onlyNeedsReviewLessonsAreQueuedInLibraryOrder() {
        val items =
            JSONArray(
                listOf(
                    lesson("done", "completed"),
                    lesson("retry-b", "needs_review"),
                    lesson("fresh", "none"),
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

    /** The panel is built from the visible lessons, so a path filter filters the panel too. */
    @Test
    fun theQueueFollowsTheVisiblePathFilter() {
        val items =
            JSONArray(
                listOf(
                    lesson("retry-beginner", "needs_review", path = "beginner"),
                    lesson("retry-intermediate", "needs_review", path = "intermediate"),
                ),
            )
        assertEquals(
            listOf("retry-beginner"),
            NeedsReviewQueue.from(visibleLessons(items, pathPicked = true, path = "beginner"))
                .map { it.s("id") },
        )
        // Before a band is chosen, and for the all-lessons band, nothing is filtered out.
        assertEquals(2, visibleLessons(items, pathPicked = false, path = "beginner").size)
        assertEquals(2, visibleLessons(items, pathPicked = true, path = "").size)
    }

    /** One level line: a module-final review never prints an empty level and zero minutes. */
    @Test
    fun theLevelLineIsTheSameInThePanelAndTheModuleList() {
        val review = lesson("review", "needs_review", moduleFinal = true)
        assertEquals("MODULE REVIEW", lessonLevelLine(arabic = false, review))
        assertEquals("مراجعة الوحدة", lessonLevelLine(arabic = true, review))
        val normal = lesson("normal", "needs_review")
        assertEquals("B1 · 12 min", lessonLevelLine(arabic = false, normal))
        assertEquals("B1 · 12 دقيقة", lessonLevelLine(arabic = true, normal))
    }

    /** The retry offer lives in the panel only; the module row does not offer it again. */
    @Test
    fun theModuleRowDoesNotOfferANeedsReviewLessonAgain() {
        assertFalse(moduleRowOffersOpen(lesson("retry", "needs_review")))
        assertTrue(moduleRowOffersOpen(lesson("done", "completed")))
        assertTrue(moduleRowOffersOpen(lesson("fresh", "none")))
    }

    /** And the row is not dead: it points at the panel where the retry offer lives. */
    @Test
    fun theModuleRowPointsANeedsReviewLessonAtThePanel() {
        assertEquals(
            "Needs review — retry it above",
            moduleRowStateLabel(arabic = false, lesson("retry", "needs_review")),
        )
        assertEquals(
            "محتاج مراجعة — عيدها من فوق",
            moduleRowStateLabel(arabic = true, lesson("retry", "needs_review")),
        )
        assertEquals("Completed and saved", moduleRowStateLabel(false, lesson("done", "completed")))
        assertEquals("Not completed yet", moduleRowStateLabel(false, lesson("fresh", "none")))
        assertEquals(null, moduleRowStateLabel(false, lesson("unknown", "needs_review", unavailable = true)))
    }
}
