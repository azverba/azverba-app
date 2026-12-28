package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * The one thing waiting for him when he opens the app. Picked from data the app already holds:
 * his recommended next lesson (his own work world: NCR, supplier mail, inspection), or the words
 * due for review. Never invented content, never more than one item.
 */
data class OneThing(
    val title: String,
    val why: String,
    val minutes: Int,
    val route: String,
    val detail: String,
    val kind: String,
)

object OneThingPicker {
    fun pick(recommendations: JSONObject?, analytics: JSONObject?, catalog: JSONArray? = null,
             ar: Boolean = false): OneThing? {
        val lesson = recommendations?.a("lessons")?.objects()?.firstOrNull()
        if (lesson != null && lesson.s("title").isNotEmpty()) {
            val objective = lesson.s("objective").ifEmpty { displayReason(lesson.s("reason")) }
            return OneThing(
                title = lesson.s("title"),
                why = objective,
                minutes = (lesson.opt("minutes") as? Number)?.toInt() ?: 10,
                route = "lesson",
                detail = lesson.s("id"),
                kind = "lesson",
            )
        }
        val due =
            (analytics?.optJSONObject("cards")?.opt("due") as? Number)?.toInt()
                ?: (recommendations?.opt("due_cards") as? Number)?.toInt()
                ?: 0
        if (due > 0)
            return OneThing(
                title = if (due == 1) "Review 1 saved word" else "Review $due saved words",
                why = "They are due today and take about three minutes.",
                minutes = 3,
                route = "vocab",
                detail = "",
                kind = "cards",
            )
        // Nothing from the account at all - no plan yet, no connection, no sign-in. The course that
        // ships inside the app is still something to do, so the card is never empty in normal use:
        // the first lesson he has not finished, chosen for him, in his own work world. An empty card
        // is the feeling that made him close the app, and it must not be reachable by doing nothing.
        val next = catalog?.objects()?.firstOrNull {
            it.s("id").isNotEmpty() && !it.optBoolean("completed")
        }
        if (next != null) {
            val title = next.s("title")
            val titleAr = next.s("title_ar")
            val objective = next.s("objective")
            val objectiveAr = next.s("objective_ar")
            return OneThing(
                title = if (ar && titleAr.isNotEmpty()) titleAr else title,
                why = if (ar && objectiveAr.isNotEmpty()) objectiveAr else objective,
                minutes = (next.opt("minutes") as? Number)?.toInt()?.takeIf { it > 0 } ?: 10,
                route = "lesson",
                detail = next.s("id"),
                kind = "lesson",
            )
        }
        return null
    }
}
