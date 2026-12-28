package com.qenglish.app

import com.qenglish.app.content.Question
import com.qenglish.app.content.QuestionBank
import com.qenglish.app.content.QuestionKind
import com.qenglish.app.content.RubricPoint
import com.qenglish.app.judge.Bands
import com.qenglish.app.judge.Delivery
import com.qenglish.app.judge.Judge
import com.qenglish.app.judge.Pause
import com.qenglish.app.judge.Signals
import org.json.JSONArray
import com.qenglish.app.store.Legacy
import com.qenglish.app.store.Store
import org.json.JSONObject

/**
 * The spoken mock interview: the app asks out loud, he answers out loud, the phone hears him,
 * judges the answer and asks the follow-up out loud. Nothing here touches the network: every
 * number in the fluency report is measured on the phone from his own recording, so the whole
 * session and the whole report work with no account at all.
 *
 * The only optional network step is the AI English polish on the report, and the report stands
 * without it.
 */

/** One partial transcript the recogniser produced, with the moment it produced it. */
data class SpeechSample(val atMs: Long, val text: String)

data class SpokenAttempt(
    val index: Int,
    val transcript: String,
    val seconds: Int,
    val words: Int,
    val wpm: Int,
    val fillers: Map<String, Int>,
    val pauses: List<Pause>,
    val longestPauseMs: Int,
    val thinkMs: Int,
    val covered: List<String>,
    val missing: List<String>,
    val notes: List<String>,
    val points: Int,
    val clean: Int,
    val score: Int,
    val signals: Signals = Signals(),
) {
    val fillerTotal: Int get() = fillers.values.sum()

    val longPauses: Int get() = pauses.count { it.ms >= Fluency.LONG_PAUSE_MS }
}

data class SpokenTurn(
    val qid: String,
    val question: String,
    val kind: String,
    val attempts: List<SpokenAttempt>,
) {
    val last: SpokenAttempt? get() = attempts.lastOrNull()

    val first: SpokenAttempt? get() = attempts.firstOrNull()
}

data class SpokenSession(
    val id: String,
    val role: String,
    val at: Long,
    val seconds: Int,
    val turns: List<SpokenTurn>,
) {
    /** How he finished, question by question: the last thing he said is what counts. */
    val score: Int
        get() = if (turns.isEmpty()) 0 else turns.sumOf { it.last?.score ?: 0 } / turns.size

    val words: Int get() = turns.sumOf { it.last?.words ?: 0 }

    val answers: Int get() = turns.sumOf { it.attempts.size }

    val fillerTotal: Int get() = turns.sumOf { it.last?.fillerTotal ?: 0 }

    val longestPauseMs: Int get() = turns.maxOfOrNull { it.last?.longestPauseMs ?: 0 } ?: 0

    val wpm: Int
        get() {
            val seconds = turns.sumOf { it.last?.seconds ?: 0 }
            return if (seconds <= 0) 0 else words * 60 / seconds
        }

    /** How many questions he actually re-did, and how much the second pass moved the numbers. */
    val replays: Int get() = turns.count { it.attempts.size > 1 }

    val gained: Int
        get() =
            turns
                .filter { it.attempts.size > 1 }
                .sumOf { (it.last?.score ?: 0) - (it.first?.score ?: 0) }
}

/**
 * The delivery measurements that only exist here, because only the call records him. Everything
 * that judges the answer - fillers, speed, pauses, coverage, the score, the bands - is in
 * [Judge], so the spoken screen and the typed screen cannot judge the same answer two ways.
 */
object Fluency {
    const val PAUSE_MS = Judge.PAUSE_MS
    const val LONG_PAUSE_MS = Judge.LONG_PAUSE_MS

    val FILLERS = Judge.FILLERS

    fun words(text: String): Int = Judge.words(text)

    fun countFillers(transcript: String): Map<String, Int> = Judge.countFillers(transcript)

    fun stripFillers(transcript: String): String {
        var text = transcript
        FILLERS.forEach { f -> text = text.replace(Judge.pattern(f), " ") }
        return text.replace(Regex("[ \\t]+"), " ").trim()
    }

    /**
     * Pauses are the gaps between the moments the recogniser heard something new. A phone
     * recogniser does not give word timings, so this is the honest measurement available: if
     * nothing new was heard for longer than [PAUSE_MS], he stopped talking for that long.
     */
    fun pauses(samples: List<SpeechSample>): List<Pause> {
        if (samples.size < 2) return emptyList()
        val out = mutableListOf<Pause>()
        var previous = samples.first()
        samples.drop(1).forEach { current ->
            val gap = (current.atMs - previous.atMs).toInt()
            if (gap >= PAUSE_MS) {
                val before = previous.text.trim().split(Regex("\\s+")).lastOrNull { it.isNotEmpty() } ?: ""
                val after = current.text.trim().split(Regex("\\s+")).firstOrNull { it.isNotEmpty() } ?: ""
                out.add(Pause(before, after, gap))
            }
            previous = current
        }
        return out
    }

    fun wpm(words: Int, seconds: Int): Int = Judge.wpm(words, seconds)

    fun clean(words: Int, seconds: Int, fillers: Int, pauses: List<Pause>): Int =
        Judge.clean(words, seconds, fillers, pauses)

    fun score(covered: Int, points: Int, clean: Int, words: Int, hasNumber: Boolean): Int =
        Judge.score(if (points <= 0) 0.0 else covered.toDouble() / points, clean, hasNumber, words)

    fun band(score: Int): String = Bands.of(score)

    fun bandAr(score: Int): String = Bands.ofAr(score)
}

/** One sentence of his, and the sentence he should say instead. */
data class SentenceFix(val original: String, val better: String, val why: String)

/**
 * The on-phone rewrite: it takes his own sentences and takes out what makes them hard to follow -
 * filler sounds, repeated words, a sentence that runs too long, "we" where the action was his.
 * It never invents facts and never adds a number he did not say.
 */
object SentenceFixer {
    private fun sentences(text: String): List<String> =
        text.split(Regex("(?<=[.!?])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }

    private fun fixOne(original: String): SentenceFix? {
        var better = original.trim()
        if (better.isEmpty()) return null
        val why = mutableListOf<String>()
        if (Fluency.countFillers(better).isNotEmpty()) {
            better = Fluency.stripFillers(better)
            why.add("Drop the filler sounds")
        }
        val deduped = better.replace(Regex("\\b([\\p{L}]+)( \\1\\b)+", RegexOption.IGNORE_CASE), "$1")
        if (deduped != better) {
            better = deduped
            why.add("You repeated the same word")
        }
        val words = better.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size > 34) {
            val cut = splitPoint(words)
            if (cut in 6 until words.size - 3) {
                val first = words.subList(0, cut).joinToString(" ").trimEnd(',', '،', ' ', ';')
                val second = words.subList(cut, words.size).joinToString(" ")
                better = "$first. ${second.replaceFirstChar { it.uppercaseChar() }}"
                why.add("One long sentence became two")
            }
        }
        if (Regex("(?<![\\p{L}])we(?![\\p{L}])", RegexOption.IGNORE_CASE).containsMatchIn(better) &&
            !Regex("(?<![\\p{L}])I(?![\\p{L}])").containsMatchIn(better)
        ) {
            better = better.replaceFirst(Regex("(?<![\\p{L}])we(?![\\p{L}])", RegexOption.IGNORE_CASE), "I")
            why.add("Say \"I\" when the action was yours")
        }
        better = better.replace(Regex("\\s+"), " ").trim().replaceFirstChar { it.uppercaseChar() }
        if (better.isNotEmpty() && better.last() !in ".!?") better += "."
        if (better.trim() == original.trim()) return null
        return SentenceFix(original.trim(), better, why.joinToString(". "))
    }

    private fun splitPoint(words: List<String>): Int {
        val middle = words.size / 2
        val candidates =
            words.indices.filter { i ->
                i in 5 until words.size - 2 &&
                    words[i].lowercase().trim(',', ';') in listOf("and", "so", "because", "but", "then", "which", "whereas")
            }
        return candidates.minByOrNull { kotlin.math.abs(it - middle) } ?: -1
    }

    /** The three sentences worth saying again, worst first. */
    fun worst(transcript: String, limit: Int = 3): List<SentenceFix> {
        val all = sentences(transcript).mapNotNull { fixOne(it) }
        return all
            .sortedByDescending { f ->
                val fillers = Fluency.countFillers(f.original).values.sum()
                val words = Fluency.words(f.original)
                fillers * 10 + if (words > 34) 6 else 0
            }
            .take(limit)
    }
}

/** Speaks the interviewer's questions out loud. Implemented on the phone; faked in tests. */
interface InterviewVoice {
    fun speak(text: String, onDone: () -> Unit)

    fun stop()
}

/** Listens to his answer. Implemented with the phone's own recogniser; faked in tests. */
interface InterviewEars {
    val available: Boolean

    /** Called with the whole transcript so far each time the recogniser hears more. */
    fun listen(onText: (String) -> Unit, onProblem: (String) -> Unit)

    fun stop()
}

data class SpokenState(
    val phase: String = "idle",
    val question: Question? = null,
    val turnIndex: Int = 0,
    val attemptIndex: Int = 1,
    val live: String = "",
    val answerMs: Long = 0,
    val last: SpokenAttempt? = null,
    val turns: List<SpokenTurn> = emptyList(),
    val message: String = "",
    val sessionSeconds: Int = 0,
    val remainingMs: Long = 0,
    val reason: String = "",
    val reasonAr: String = "",
    val quiet: Boolean = false,
) {
    val listening: Boolean get() = phase == "listening"

    val speaking: Boolean get() = phase == "asking"
}

/**
 * The call itself, as a state machine: ask out loud, listen, judge, ask the follow-up out loud,
 * and never wait for a tap. Every clock read goes through [clock] so a test can drive a whole
 * session in milliseconds and still get real numbers.
 */
class SpokenInterviewEngine(
    private val role: String,
    private val voice: InterviewVoice,
    private val ears: InterviewEars,
    private val clock: () -> Long,
    private val publish: (SpokenState) -> Unit,
    private val finish: (SpokenSession) -> Unit,
    private val seedTurns: List<SpokenTurn> = emptyList(),
    private val onlyQuestion: Question? = null,
    private val sessionId: String = "",
    private val sessionAt: Long = 0L,
    // The interview is ended by the clock, not by a question count; the cap is only a safety net.
    private val size: Int = 40,
    private val quietMs: Int = 2200,
    private val noSpeechMs: Int = 9000,
    private val maxAnswerMs: Int = 180_000,
    private val autoAdvanceMs: Int = 2200,
    private val durationMs: Long = 15 * 60 * 1000L,
) {
    private val turns = seedTurns.toMutableList()
    private val asked = seedTurns.map { it.qid }.toMutableSet()
    private var question: Question? = null
    private var attemptIndex = 1
    private var questionNo = 0
    private var samples = mutableListOf<SpeechSample>()
    private var answerStart = 0L
    private var lastText = ""
    private var lastChange = 0L
    private var sessionStart = 0L
    private var scoredAt = 0L
    private var phase = "idle"
    private var live = ""
    private var message = ""
    private var silentWindows = 0
    private var done = false
    private var reason = ""
    private var reasonAr = ""

    private fun publishNow() {
        val now = clock()
        publish(
            SpokenState(
                phase = phase,
                question = question,
                turnIndex = if (questionNo > 0) questionNo else 1,
                attemptIndex = attemptIndex,
                live = live,
                answerMs = if (answerStart > 0 && phase == "listening") now - answerStart else 0,
                last = turns.lastOrNull()?.last,
                turns = turns.toList(),
                message = message,
                sessionSeconds = if (sessionStart > 0) ((now - sessionStart) / 1000).toInt() else 0,
                remainingMs = if (sessionStart > 0) (durationMs - (now - sessionStart)).coerceAtLeast(0) else durationMs,
                reason = reason,
                reasonAr = reasonAr,
                quiet = phase == "listening" && live.isEmpty(),
            )
        )
    }

    fun start() {
        if (phase != "idle") return
        sessionStart = clock()
        val opening = InterviewPool.opening(role)
        val first = onlyQuestion ?: opening
        // The opening is not following anything he said; only later questions carry a reason.
        reason = ""
        ask(first)
    }

    private fun ask(q: Question) {
        question = q
        asked.add(q.id)
        samples = mutableListOf()
        live = ""
        lastText = ""
        message = ""
        silentWindows = 0
        phase = "asking"
        if (turns.none { it.qid == q.id } || turns.lastOrNull()?.qid != q.id) questionNo = turns.size + 1
        answerStart = 0
        lastChange = clock()
        publishNow()
        voice.speak(q.text) { beginListening() }
    }

    private fun beginListening() {
        if (phase != "asking" || done) return
        phase = "listening"
        answerStart = clock()
        lastChange = answerStart
        samples = mutableListOf()
        publishNow()
        listen()
    }

    private fun listen() {
        ears.listen(
            onText = { text -> heard(text) },
            onProblem = { problem ->
                if (phase == "listening") {
                    message = problem
                    publishNow()
                }
            },
        )
    }

    private fun heard(text: String) {
        if (phase != "listening") return
        val t = text.trim()
        if (t.isEmpty()) return
        val now = clock()
        val previousWords = Fluency.words(lastText)
        if (t != lastText) {
            // A recogniser that restarts mid-answer reports the new segment on its own: keep both.
            live = if (previousWords == 0 || t.length >= lastText.length || lastText.startsWith(t)) t else (lastText + " " + t).trim()
            if (live != lastText) {
                samples.add(SpeechSample(now, live))
                lastChange = now
                message = ""
            }
            lastText = live
            publishNow()
        }
    }

    /** Called by the UI a few times a second. Decides when the answer is over. */
    fun tick() {
        if (done) return
        val now = clock()
        if (phase != "idle" && sessionStart > 0 && now - sessionStart >= durationMs && turns.isNotEmpty()) {
            finishSession()
            return
        }
        when (phase) {
            "listening" -> {
                val spent = now - answerStart
                val quiet = now - lastChange
                if (live.isNotEmpty() && quiet >= quietMs) finalize()
                else if (live.isEmpty() && spent >= noSpeechMs) {
                    silentWindows++
                    if (silentWindows >= 2) finalize()
                    else {
                        // Say nothing; just keep the microphone open, the way a call would.
                        lastChange = now
                        message = "I cannot hear you yet. Speak when you are ready."
                        ears.stop()
                        listen()
                        publishNow()
                    }
                } else if (spent >= maxAnswerMs) finalize()
                else publishNow()
            }
            "scored" -> if (autoAdvanceMs > 0 && now - scoredAt >= autoAdvanceMs) advance()
            else -> publishNow()
        }
    }

    /** He tapped "say it again": the same question, one more attempt, kept for the report. */
    fun again() {
        val q = question ?: return
        if (done) return
        ears.stop()
        attemptIndex = turns.firstOrNull { it.qid == q.id }?.attempts?.size?.plus(1) ?: (attemptIndex + 1)
        ask(q)
    }

    /** Move on now instead of waiting for the automatic advance. */
    fun advance() {
        if (done) return
        val q = question ?: return
        ears.stop()
        val planned = if (onlyQuestion != null || turns.size >= size) null else InterviewPlanner.next(role, turns, asked.toSet())
        val next =
            if (onlyQuestion != null) null
            else if (planned == null) null
            else planned
        reason = if (planned != null) InterviewPlanner.reason(role, turns, planned) else ""
        reasonAr = if (planned != null) InterviewPlanner.reasonAr(role, turns, planned) else ""
        if (next == null) finishSession() else {
            attemptIndex = 1
            ask(next)
        }
    }

    fun stop() {
        ears.stop()
        voice.stop()
        if (!done && turns.isNotEmpty()) finishSession()
        done = true
    }

    private fun finalize() {
        val q = question ?: return
        val now = clock()
        val text = live.trim()
        // The answer ends when he stopped talking, not when the quiet window expired.
        val end = if (lastChange > answerStart) lastChange else now
        val seconds = ((end - answerStart) / 1000).toInt().coerceAtLeast(1)
        val words = Fluency.words(text)
        val fillers = Fluency.countFillers(text)
        val pauses = Fluency.pauses(samples)
        val think = ((samples.firstOrNull()?.atMs ?: now) - answerStart).toInt().coerceAtLeast(0)
        val verdict = Judge.evaluate(q, text, Delivery(seconds, fillers.values.sum(), pauses))
        val attempt =
            SpokenAttempt(
                index = attemptIndex,
                transcript = text,
                seconds = seconds,
                words = words,
                wpm = Fluency.wpm(words, seconds),
                fillers = fillers,
                pauses = pauses,
                longestPauseMs = pauses.maxOfOrNull { it.ms } ?: 0,
                thinkMs = think,
                covered = verdict.covered,
                missing = verdict.missing,
                notes = verdict.notes,
                points = q.points.size,
                clean = verdict.clean ?: 0,
                score = verdict.score,
                signals = verdict.signals,
            )
        val existing = turns.indexOfFirst { it.qid == q.id }
        if (existing >= 0) {
            val turn = turns[existing]
            turns[existing] = turn.copy(attempts = turn.attempts + attempt)
        } else {
            turns.add(SpokenTurn(q.id, q.text, q.kind, listOf(attempt)))
        }
        ears.stop()
        phase = "scored"
        scoredAt = now
        message = ""
        publishNow()
    }

    private fun finishSession() {
        if (done) return
        done = true
        phase = "done"
        ears.stop()
        voice.stop()
        publishNow()
        finish(
            SpokenSession(
                id = sessionId.ifEmpty { "spoken-" + sessionStart },
                role = role,
                at = if (sessionAt > 0) sessionAt else sessionStart,
                seconds = ((clock() - sessionStart) / 1000).toInt().coerceAtLeast(1),
                turns = turns.toList(),
            )
        )
    }
}

object SpokenStore {
    const val PATH = "mock/spoken/v1"
    const val MAX = 5
    /** The document's schema this code writes. Version 1 was the pre-envelope 0.30-0.32 shape. */
    const val VERSION = 2

    private val codec = Legacy.codec(PATH, VERSION, ::parseRaw, ::encodeRaw)

    /** The whole document, upgraded from an older one on the way. */
    fun parse(raw: String): List<SpokenSession> = Legacy.valueOf(Store.decode(codec, raw), emptyList())

    /** Reads the document through the store layer and writes back an upgraded one. */
    suspend fun load(repo: Repository): List<SpokenSession> =
        Store.load(codec, { repo.draft(PATH) }, { repo.draft(PATH, it) }) ?: emptyList()

    fun encode(value: List<SpokenSession>): String = Store.encode(codec, value)


    private fun parseRaw(raw: String): List<SpokenSession> =
        runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("sessions") ?: return emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val turns = mutableListOf<SpokenTurn>()
                val ta = o.optJSONArray("turns")
                if (ta != null)
                    for (j in 0 until ta.length()) {
                        val t = ta.optJSONObject(j) ?: continue
                        val attempts = mutableListOf<SpokenAttempt>()
                        val aa = t.optJSONArray("attempts")
                        if (aa != null)
                            for (k in 0 until aa.length()) {
                                val a = aa.optJSONObject(k) ?: continue
                                attempts.add(readAttempt(a))
                            }
                        if (attempts.isNotEmpty())
                            turns.add(SpokenTurn(t.optString("qid"), t.optString("question"), t.optString("kind"), attempts))
                    }
                if (turns.isEmpty()) return@mapNotNull null
                SpokenSession(
                    id = o.optString("id", i.toString()),
                    role = o.optString("role", "iqc"),
                    at = o.optLong("at", 0L),
                    seconds = o.optInt("seconds"),
                    turns = turns,
                )
            }
        }.getOrDefault(emptyList())

    private fun readAttempt(a: JSONObject): SpokenAttempt {
        val fillers = linkedMapOf<String, Int>()
        a.optJSONObject("fillers")?.let { f ->
            f.keys().forEach { k -> fillers[k] = f.optInt(k) }
        }
        val pauses = mutableListOf<Pause>()
        a.optJSONArray("pauses")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                pauses.add(Pause(p.optString("before"), p.optString("after"), p.optInt("ms")))
            }
        }
        return SpokenAttempt(
            index = a.optInt("index", 1),
            transcript = a.optString("transcript"),
            seconds = a.optInt("seconds"),
            words = a.optInt("words"),
            wpm = a.optInt("wpm"),
            fillers = fillers,
            pauses = pauses,
            longestPauseMs = a.optInt("longestPauseMs"),
            thinkMs = a.optInt("thinkMs"),
            covered = a.optJSONArray("covered")?.let { x -> (0 until x.length()).map { x.optString(it) } } ?: emptyList(),
            missing = a.optJSONArray("missing")?.let { x -> (0 until x.length()).map { x.optString(it) } } ?: emptyList(),
            notes = a.optJSONArray("notes")?.let { x -> (0 until x.length()).map { x.optString(it) } } ?: emptyList(),
            points = a.optInt("points"),
            clean = a.optInt("clean"),
            score = a.optInt("score"),
        )
    }

    private fun writeAttempt(a: SpokenAttempt): JSONObject {
        val fillers = JSONObject()
        a.fillers.forEach { (k, v) -> fillers.put(k, v) }
        val pauses = JSONArray()
        a.pauses.forEach { pauses.put(JSONObject().put("before", it.beforeWord).put("after", it.afterWord).put("ms", it.ms)) }
        return JSONObject()
            .put("index", a.index)
            .put("transcript", a.transcript)
            .put("seconds", a.seconds)
            .put("words", a.words)
            .put("wpm", a.wpm)
            .put("fillers", fillers)
            .put("pauses", pauses)
            .put("longestPauseMs", a.longestPauseMs)
            .put("thinkMs", a.thinkMs)
            .put("covered", JSONArray(a.covered))
            .put("missing", JSONArray(a.missing))
            .put("notes", JSONArray(a.notes))
            .put("points", a.points)
            .put("clean", a.clean)
            .put("score", a.score)
    }

    private fun encodeRaw(list: List<SpokenSession>): String {
        val arr = JSONArray()
        list.forEach { s ->
            val turns = JSONArray()
            s.turns.forEach { t ->
                val attempts = JSONArray()
                t.attempts.forEach { attempts.put(writeAttempt(it)) }
                turns.put(JSONObject().put("qid", t.qid).put("question", t.question).put("kind", t.kind).put("attempts", attempts))
            }
            arr.put(JSONObject().put("id", s.id).put("role", s.role).put("at", s.at).put("seconds", s.seconds).put("turns", turns))
        }
        return JSONObject().put("sessions", arr).toString()
    }

    fun add(list: List<SpokenSession>, session: SpokenSession): List<SpokenSession> =
        (listOf(session) + list.filter { it.id != session.id }).take(MAX)
}
