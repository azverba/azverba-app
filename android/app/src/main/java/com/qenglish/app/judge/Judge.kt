package com.qenglish.app.judge

import com.qenglish.app.content.Question

/**
 * The one judge.
 *
 * Every screen that reacts to an answer asks this file the same question and gets the same answer:
 * the typed interview, the six-question mock and the fifteen-minute spoken interview. The rubric
 * coverage, the length rule, the number rule, the filler rule, the "we" rule, the score and the
 * bands live here and nowhere else, so one answer cannot be judged two ways by two screens.
 *
 * The delivery numbers (speed, pauses) only exist when he actually spoke; when they are missing the
 * score is built from the same weights with the delivery share folded into coverage, and the bands
 * are the same bands.
 */

/** A gap where he stopped talking, named by the words either side so he can find it again. */
data class Pause(val beforeWord: String, val afterWord: String, val ms: Int)

/** What the recording measured. Absent for a typed answer. */
data class Delivery(val seconds: Int, val fillers: Int, val pauses: List<Pause>) {
    val longPauses: Int get() = pauses.count { it.ms >= Judge.LONG_PAUSE_MS }
}

/**
 * The structured facts about one answer. Nothing downstream reads note text to decide anything:
 * the follow-up planner, the score and the screens all read these fields.
 */
data class Signals(
    val words: Int = 0,
    val hasNumber: Boolean = false,
    val iCount: Int = 0,
    val weCount: Int = 0,
    val fillers: Map<String, Int> = emptyMap(),
    val topics: Set<String> = emptySet(),
    val coveredPoints: Int = 0,
    val totalPoints: Int = 0,
    val longPauses: Int = 0,
) {
    val fillerTotal: Int get() = fillers.values.sum()

    val weOverI: Boolean get() = weCount > iCount

    /** He said the sampling plan, not just "we check some units". */
    val samplingPlanNamed: Boolean get() = TOPIC_SAMPLING in topics

    val coverage: Double get() = if (totalPoints <= 0) 0.0 else coveredPoints.toDouble() / totalPoints

    companion object {
        const val TOPIC_SAMPLING = "sampling"
        const val TOPIC_8D = "8d"
        const val TOPIC_AUDIT = "audit"
        const val TOPIC_CONTAINMENT = "containment"
        const val TOPIC_ROOT_CAUSE = "rootcause"
    }
}

/** What one answer earned. [clean] is null when there was no recording. */
data class Verdict(
    val covered: List<String>,
    val missing: List<String>,
    val notes: List<String>,
    val words: Int,
    val signals: Signals,
    val clean: Int?,
    val score: Int,
) {
    val band: String get() = Bands.of(score)

    val bandAr: String get() = Bands.ofAr(score)
}

/** The one set of bands. Every screen shows these words for the same number. */
object Bands {
    const val STRONG = 80
    const val GETTING_THERE = 65

    fun of(score: Int): String =
        when {
            score >= STRONG -> "Strong for a first pass"
            score >= GETTING_THERE -> "Getting there"
            else -> "Needs work"
        }

    fun ofAr(score: Int): String =
        when {
            score >= STRONG -> "قوي كبداية"
            score >= GETTING_THERE -> "في الطريق"
            else -> "محتاج شغل"
        }
}

object Judge {
    const val PAUSE_MS = 800
    const val LONG_PAUSE_MS = 1200

    /** Shortest answer worth judging, and the length an interviewer stops listening after. */
    const val MIN_WORDS = 35
    const val MAX_WORDS = 200
    const val GOOD_WORDS = 45

    /** Filler sounds and filler phrases, the ones an interviewer notices. */
    val FILLERS =
        listOf(
            "you know", "i mean", "sort of", "kind of",
            // "mm" is deliberately not here: in his work it is millimetres ("12 mm scratch"), not a filler.
            "um", "uh", "erm", "er", "ah", "hmm", "basically",
            "يعني", "امم", "أمم",
        )

    /** The topics a follow-up reacts to. One table, so a screen never greps the answer itself. */
    private val TOPIC_WORDS =
        linkedMapOf(
            Signals.TOPIC_8D to listOf("8d", "d3", "d4", "d5", "corrective action", "capa"),
            Signals.TOPIC_SAMPLING to listOf("aql", "sampling", "sample size", "iso 2859", "inspection level"),
            Signals.TOPIC_AUDIT to listOf("audit"),
            Signals.TOPIC_CONTAINMENT to listOf("containment", "contain", "quarantine", " on hold", "stop the line", "sorted", "sort the stock"),
            Signals.TOPIC_ROOT_CAUSE to listOf("root cause", "5 why", "five why", "fishbone", "ishikawa", "why it happened"),
        )

    fun pattern(text: String) =
        Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(text) + "(?![\\p{L}\\p{N}])")

    fun words(text: String): Int = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

    /** Every filler he used, counted once per phrase, longest phrase first. */
    fun countFillers(transcript: String): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        var rest = transcript.lowercase()
        FILLERS.filter { it.contains(' ') }.forEach { f ->
            val n = pattern(f).findAll(rest).count()
            if (n > 0) {
                out[f] = n
                rest = rest.replace(pattern(f), " ")
            }
        }
        FILLERS.filter { !it.contains(' ') }.forEach { f ->
            val n = pattern(f).findAll(rest).count()
            if (n > 0) {
                out[f] = n
                rest = rest.replace(pattern(f), " ")
            }
        }
        return out
    }

    /** Which topics he touched, from the one table above. */
    fun topicsOf(text: String): Set<String> {
        val lower = " " + text.lowercase().replace("\n", " ") + " "
        val out = linkedSetOf<String>()
        TOPIC_WORDS.forEach { (topic, words) -> if (words.any { lower.contains(it) }) out.add(topic) }
        return out
    }

    fun wpm(words: Int, seconds: Int): Int = if (seconds <= 0) 0 else (words * 60.0 / seconds).toInt()

    /**
     * How clean the delivery was, 0-100: a comfortable interview speed, few filler sounds and few
     * long stops. Delivery only; what he covered is scored separately.
     */
    fun clean(words: Int, seconds: Int, fillers: Int, pauses: List<Pause>): Int {
        if (words < 3 || seconds <= 0) return 0
        val speed = wpm(words, seconds).toDouble()
        val speedScore =
            when {
                speed < 70 -> 45.0
                speed < 105 -> 45.0 + (speed - 70.0) * (55.0 / 35.0)
                speed <= 150 -> 100.0
                speed <= 190 -> 100.0 - (speed - 150.0) * (30.0 / 40.0)
                else -> 60.0
            }
        val fillerPenalty = (fillers * 100.0 / words * 7.0).coerceAtMost(40.0)
        val minutes = seconds / 60.0
        val longPauses = pauses.count { it.ms >= LONG_PAUSE_MS }
        val perMinute = if (minutes < 0.25) longPauses.toDouble() else longPauses / minutes
        val pausePenalty = (perMinute * 6.0).coerceAtMost(30.0)
        return (speedScore - fillerPenalty - pausePenalty).toInt().coerceIn(0, 100)
    }

    /**
     * The one scoring function. With a recording the delivery carries 35 points; without one those
     * points go to the rubric, so a typed answer and a spoken answer are weighed the same way.
     */
    fun score(coverage: Double, clean: Int?, hasNumber: Boolean, words: Int): Int {
        val length = (words / GOOD_WORDS.toDouble()).coerceAtMost(1.0)
        val number = if (hasNumber) 1.0 else 0.0
        val value =
            if (clean == null) coverage * 80 + number * 10 + length * 10
            else coverage * 45 + clean * 0.35 + number * 10 + length * 10
        return value.toInt().coerceIn(0, 100)
    }

    /** The structured facts about an answer, with or without a question to score it against. */
    fun signals(question: Question?, answer: String, delivery: Delivery? = null): Signals {
        val text = " " + answer.lowercase().replace("\n", " ") + " "
        val covered =
            question?.points?.count { point -> point.words.any { text.contains(it) } } ?: 0
        val topics = topicsOf(answer).toMutableSet()
        if (covered > 0 && question != null) {
            val sampling = question.points.filter { it.label.contains("sampling") }
            if (sampling.isNotEmpty() && sampling.all { point -> point.words.any { text.contains(it) } })
                topics.add(Signals.TOPIC_SAMPLING)
        }
        return Signals(
            words = words(answer),
            hasNumber = answer.any { it.isDigit() },
            iCount = Regex("\\bI\\b").findAll(answer).count(),
            weCount = Regex("\\bwe\\b", RegexOption.IGNORE_CASE).findAll(answer).count(),
            fillers = countFillers(answer),
            topics = topics,
            coveredPoints = covered,
            totalPoints = question?.points?.size ?: 0,
            longPauses = delivery?.longPauses ?: 0,
        )
    }

    /** The whole verdict for one answer: what it covered, what it missed, the notes, the score. */
    fun evaluate(question: Question, answer: String, delivery: Delivery? = null): Verdict {
        val text = " " + answer.lowercase().replace("\n", " ") + " "
        val covered = mutableListOf<String>()
        val missing = mutableListOf<String>()
        question.points.forEach { point ->
            if (point.words.any { text.contains(it) }) covered.add(point.label) else missing.add(point.label)
        }
        val signals = signals(question, answer, delivery)
        val notes = mutableListOf<String>()
        if (signals.words < MIN_WORDS) notes.add("Too short for an interview answer. Aim for 60 to 120 words.")
        if (signals.words > MAX_WORDS) notes.add("Long. An interviewer stops listening after about two minutes; cut it down.")
        if (!signals.hasNumber) notes.add("No number anywhere. Name a rate, a lot size or a date.")
        val filler = signals.fillers.keys.firstOrNull()
        if (filler != null) notes.add("Drop the filler word \"$filler\".")
        if (signals.weOverI) notes.add("You say \"we\" more than \"I\". Interviewers are hiring you, not the team.")
        if (missing.isEmpty()) notes.add("Every element is there. Say it out loud once before the interview.")
        val clean = if (delivery != null) clean(signals.words, delivery.seconds, delivery.fillers, delivery.pauses) else null
        val score = score(signals.coverage, clean, signals.hasNumber, signals.words)
        return Verdict(covered, missing, notes, signals.words, signals, clean, score)
    }
}
