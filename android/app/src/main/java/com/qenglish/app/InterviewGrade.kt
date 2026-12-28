package com.qenglish.app

import org.json.JSONObject

/**
 * The English of a whole interview, graded in one request.
 *
 * A fifteen-minute session used to ask the model about every answer separately, which spent the
 * day's free quota in a couple of interviews. The session is now sent once, at the end, and comes
 * back as one set of fixes. Everything the learner sees in the report (speed, fillers, pauses,
 * coverage, the score) is measured on the phone and never depends on this.
 *
 * One reply for a whole session can arrive short: the server keeps the answers it finished and
 * marks the rest `graded: false`, so half a grade is shown as half a grade instead of nothing.
 */

/** One answer's fixes: the lines to say better, and one sentence about that answer. */
data class TurnGrade(val qid: String, val fixes: List<AiIssue>, val note: String, val graded: Boolean = true)

data class InterviewGrade(val turns: List<TurnGrade>, val summary: String) {
    fun forQid(qid: String): TurnGrade? = turns.firstOrNull { it.qid == qid }

    /** The answers the server actually graded. */
    val gradedCount: Int get() = turns.count { it.graded }

    /** True when the reply came back short: some answers have no grade, which is not a verdict on them. */
    val partial: Boolean get() = turns.any { !it.graded }
}

object InterviewGradeReader {
    fun read(raw: JSONObject): InterviewGrade? {
        val arr = raw.optJSONArray("turns") ?: return null
        val turns = mutableListOf<TurnGrade>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val qid = row.optString("qid", "").trim()
            if (qid.isEmpty()) continue
            val fixes = mutableListOf<AiIssue>()
            val fa = row.optJSONArray("fixes")
            if (fa != null)
                for (j in 0 until fa.length()) {
                    val f = fa.optJSONObject(j) ?: continue
                    val original = f.optString("original", "").trim()
                    val corrected = f.optString("corrected", "").trim()
                    if (original.isNotEmpty() && corrected.isNotEmpty() && original != corrected)
                        fixes.add(AiIssue(original, corrected, f.optString("why", "").trim()))
                }
            val graded = !row.has("graded") || row.optBoolean("graded", true)
            turns.add(TurnGrade(qid, fixes.take(3), row.optString("note", "").trim(), graded))
        }
        val summary = raw.optString("summary", "").trim()
        if (turns.isEmpty() && summary.isEmpty()) return null
        return InterviewGrade(turns, summary)
    }
}

/**
 * How many AI requests one interview may make. Two is enough for the session grade and one retry;
 * a bug in the report can never spend the rest of the day's quota.
 *
 * A request is counted only once the server has graded something. A failed request, or one that
 * came back with nothing usable in it, gave the learner nothing, so it must not use up the
 * session's allowance; before this, a server hiccup could spend both requests and leave him with
 * no grade and no way to ask again.
 */
class SessionAiBudget(private val max: Int = DEFAULT_MAX) {
    var used = 0
        private set

    val spent: Boolean get() = used >= max

    /** True when a request may go out. Nothing is counted until the answer comes back graded. */
    fun mayAsk(): Boolean = used < max

    /** The server graded something: this request is spent. */
    fun charge() {
        if (used < max) used++
    }

    companion object {
        const val DEFAULT_MAX = 2
    }
}

/**
 * Why the grade did not come back, in the learner's terms.
 *
 * The server answers a failure with a reason it can act on: a `code` for what happened and
 * `retry_after_seconds` for when asking again could work. One sentence for all of them - "the AI is
 * unavailable" - was true of none of them: the daily allowance running out is not an outage, and
 * telling him to try again when the allowance is gone is telling him to walk into the same wall.
 */
enum class GradeTrouble {
    /** Today's free allowance is used up. Asking again today cannot work. */
    SPENT_TODAY,

    /** This month's allowance is used up. Same, but the wait is longer. */
    SPENT_THIS_MONTH,

    /** The AI service refused the request: nothing was wrong with his answers. */
    SERVICE,

    /** The AI answered but the answer could not be read, even after a retry. */
    UNREADABLE,

    /** Anything we cannot name, including a network failure. */
    UNKNOWN;

    /** A retry that cannot work is not offered. */
    val canRetry: Boolean get() = this != SPENT_TODAY && this != SPENT_THIS_MONTH
}

/** Reads the reason out of a failed grade: the server's `code`, or the status when there is none. */
object GradeTroubleReader {
    fun read(status: Int, body: String): GradeTrouble {
        val reason = runCatching { JSONObject(body).optString("code", "") }.getOrDefault("")
        return when (reason) {
            "budget_day" -> GradeTrouble.SPENT_TODAY
            "budget_month" -> GradeTrouble.SPENT_THIS_MONTH
            "provider" -> GradeTrouble.SERVICE
            "unreadable" -> GradeTrouble.UNREADABLE
            else -> if (status == 429) GradeTrouble.SPENT_TODAY else GradeTrouble.UNKNOWN
        }
    }
}

/** What he reads, in the app's two languages. Never a status code, never the provider's words. */
data class GradeTroubleCopy(val en: String, val ar: String) {
    companion object {
        fun of(trouble: GradeTrouble): GradeTroubleCopy = when (trouble) {
            GradeTrouble.SPENT_TODAY -> GradeTroubleCopy(
                "You've used today's free AI allowance. Your answers are kept, and everything measured on the phone still counts. The polish works again tomorrow.",
                "خلصت حصة الذكاء الاصطناعي المجانية النهاردة. إجاباتك محفوظة، وكل اللي اتقاس على الموبايل لسه محسوب. التظبيط هيرجع يشتغل بكرة.",
            )
            GradeTrouble.SPENT_THIS_MONTH -> GradeTroubleCopy(
                "This month's free AI allowance is used up. Your answers are kept, and everything measured on the phone still counts.",
                "حصة الشهر ده من الذكاء الاصطناعي خلصت. إجاباتك محفوظة، وكل اللي اتقاس على الموبايل لسه محسوب.",
            )
            GradeTrouble.SERVICE -> GradeTroubleCopy(
                "The AI service refused this request just now. Your answers are kept. Try again in a minute.",
                "خدمة الذكاء الاصطناعي رفضت الطلب دلوقتي. إجاباتك محفوظة. جرّب تاني بعد دقيقة.",
            )
            GradeTrouble.UNREADABLE -> GradeTroubleCopy(
                "The AI's answer came back unreadable, even after a retry. Your answers are kept. Try again in a minute.",
                "رد الذكاء الاصطناعي جه مش مفهوم، حتى بعد إعادة المحاولة. إجاباتك محفوظة. جرّب تاني بعد دقيقة.",
            )
            GradeTrouble.UNKNOWN -> GradeTroubleCopy(
                "The AI is unavailable right now. Everything above still stands.",
                "الذكاء الاصطناعي مش متاح دلوقتي. كل اللي فوق لسه شغال.",
            )
        }
    }
}
