package com.qenglish.app

import com.qenglish.app.content.Question
import com.qenglish.app.content.QuestionBank
import com.qenglish.app.content.RubricPoint
import org.json.JSONArray
import com.qenglish.app.store.Codec
import com.qenglish.app.store.Load
import com.qenglish.app.store.Store
import org.json.JSONObject

/**
 * The 0.32 interview: fifteen minutes on one role, questions that circle back to whatever he left
 * thin earlier, a report that names the specific weaknesses with the evidence from his own answers,
 * and a two-week plan built from them.
 *
 * All of it is decided on the phone from what he said. No account, no network, no AI: the AI only
 * sharpens the wording when he is signed in, and nothing here waits for it.
 */

/**
 * The fifteen-minute interview's view of the one bank: the role's questions in the order the
 * interview walks them. No question is written here; content/QuestionBank.kt owns them all.
 */
object InterviewPool {
    fun all(role: String): List<Question> = QuestionBank.forRole(role)

    fun opening(role: String): Question = all(role).first()

    fun byId(role: String, id: String): Question? = QuestionBank.byId(role, id)

    fun roleLabel(role: String): Pair<String, String> = QuestionBank.roleLabel(role)

    fun roleSub(role: String): String = QuestionBank.roleSub(role)

    fun threadLabel(thread: String): String = QuestionBank.threadLabel(thread)

    fun threadLabelAr(thread: String): String = QuestionBank.threadLabelAr(thread)
}

/**
 * Picks the next question: it goes back to a thread he left thin earlier, wherever that was in the
 * interview, and only then moves to something new. All of it on the phone.
 */
object InterviewPlanner {
    fun next(role: String, turns: List<SpokenTurn>, asked: Set<String>): Question? {
        val pool = InterviewPool.all(role)
        val open = pool.filter { it.id !in asked }
        if (open.isEmpty()) return null
        // The threads he answered thinly, most recent first: a missing rubric point is the signal.
        val thin =
            turns
                .sortedByDescending { turns.indexOf(it) }
                .filter { (it.last?.missing?.size ?: 0) > 0 }
                .mapNotNull { turn -> InterviewPool.byId(role, turn.qid)?.thread }
                .distinct()
        for (thread in thin) {
            val candidate = open.firstOrNull { it.thread == thread }
            if (candidate != null) return candidate
        }
        return open.first()
    }

    /**
     * Why this question is being asked now, as one clean sentence the screen can show as it stands.
     * It never carries a thread slug: the thread is named the way he would say it.
     */
    fun reason(role: String, turns: List<SpokenTurn>, next: Question): String {
        val earlier = turns.firstOrNull { turn -> InterviewPool.byId(role, turn.qid)?.thread == next.thread }
        val thread = InterviewPool.threadLabel(next.thread)
        return if (earlier != null) "Back to what you left thin: $thread." else "Next: $thread."
    }

    /** The same sentence in Arabic, so the line reads as one phrase in either language. */
    fun reasonAr(role: String, turns: List<SpokenTurn>, next: Question): String {
        val earlier = turns.firstOrNull { turn -> InterviewPool.byId(role, turn.qid)?.thread == next.thread }
        val thread = InterviewPool.threadLabelAr(next.thread)
        return if (earlier != null) "رجوع للحاجة اللي سبتها ناقصة: $thread." else "بعد كده: $thread."
    }
}

/** One weakness, with the evidence from his own answer. */
data class Weakness(
    val kind: String,
    val label: String,
    val labelAr: String,
    val count: Int,
    val evidence: String,
    val questionIds: List<String>,
)

/**
 * The report he asked for: not a score, but the specific things he does wrong, counted across the
 * whole interview, each with a line of his own as proof.
 */
object WeaknessReport {
    private fun firstSentence(text: String): String {
        val clean = text.trim()
        if (clean.isEmpty()) return ""
        val cut = clean.indexOfFirst { it == '.' || it == '?' || it == '!' }
        val s = if (cut > 0) clean.substring(0, cut + 1) else clean
        return if (s.length > 140) s.take(137) + "…" else s
    }

    fun analyse(turns: List<SpokenTurn>): List<Weakness> {
        val answers = turns.mapNotNull { it.last }
        if (answers.isEmpty()) return emptyList()
        val out = mutableListOf<Weakness>()

        fun add(kind: String, en: String, ar: String, hits: List<SpokenAttempt>, pick: (SpokenAttempt) -> String = { firstSentence(it.transcript) }) {
            if (hits.isEmpty()) return
            out.add(
                Weakness(
                    kind = kind,
                    label = en,
                    labelAr = ar,
                    count = hits.size,
                    evidence = pick(hits.first()),
                    questionIds = turns.filter { t -> hits.any { it === t.last } }.map { it.qid },
                )
            )
        }

        add("numbers", "No number anywhere in the answer", "مفيش أي رقم في الإجابة", answers.filter { a -> a.transcript.none { it.isDigit() } })
        add(
            "sampling",
            "Never names the sampling plan (AQL, ISO 2859, sample size)",
            "مبيذكرش خطة العينات (AQL أو ISO 2859 أو حجم العينة)",
            answers.filter { a -> a.missing.any { it.contains("sampling", true) } },
        )
        add(
            "we",
            "Says \"we\" where the action was his",
            "بيقول \"we\" والمقصود إنه هو اللي عملها",
            answers.filter { a -> a.notes.any { it.contains("\"we\"") } },
        )
        add("short", "Answers too short to convince anyone", "إجابات قصيرة مش مقنعة", answers.filter { it.words < 35 })
        add("long", "Rambles past two minutes", "بيطول أكتر من دقيقتين", answers.filter { it.seconds > 120 || it.words > 200 })
        add(
            "fillers",
            "Filler sounds instead of a pause",
            "كلام حشو بدل السكوت",
            answers.filter { it.fillerTotal >= 3 },
            { a -> "${a.fillerTotal} filler sounds in one answer: ${a.fillers.keys.joinToString(", ")}" },
        )
        add(
            "pauses",
            "Long stops in the middle of an answer",
            "وقفات طويلة في نص الإجابة",
            answers.filter { it.longPauses >= 2 || it.longestPauseMs >= 4000 },
            { a -> "stopped ${(a.longestPauseMs / 100) / 10.0}s in one answer" },
        )
        add("slow", "Speaks too slowly to sound sure", "بيتكلم ببطء يخلي شكله مش واثق", answers.filter { it.wpm in 1..85 })
        add(
            "missed",
            "Leaves rubric points out that the interviewer is listening for",
            "بيسيب نقاط المحاور مستني يسمعها",
            answers.filter { it.missing.size >= 2 },
            { a -> "missed: ${a.missing.take(2).joinToString(", ")}" },
        )
        return out.sortedByDescending { it.count }.take(6)
    }
}

data class PlanDay(
    val day: Int,
    val focus: String,
    val focusAr: String,
    val questions: List<String>,
    val drill: String,
    val done: Boolean = false,
)

data class TwoWeekPlan(val at: Long, val role: String, val days: List<PlanDay>)

/** The two weeks, built from what the interview actually found. */
object PlanBuilder {
    private val focusEn =
        mapOf(
            "numbers" to "Put a number in every answer",
            "sampling" to "Say the sampling plan out loud",
            "we" to "Say \"I\" when the action was yours",
            "short" to "Answer for 60 to 90 seconds",
            "long" to "Land the answer inside two minutes",
            "fillers" to "Cut the filler sounds",
            "pauses" to "Hold the pause instead of the sound",
            "slow" to "Lift the speed to a normal interview pace",
            "missed" to "Cover every rubric point",
        )

    private val focusAr =
        mapOf(
            "numbers" to "حط رقم في كل إجابة",
            "sampling" to "قول خطة العينات بصوت عالي",
            "we" to "قول \"I\" لما الفعل يكون فعلك",
            "short" to "جاوب من 60 لـ 90 ثانية",
            "long" to "اقفل الإجابة في أقل من دقيقتين",
            "fillers" to "شيل كلام الحشو",
            "pauses" to "اسكت بدل ما تقول حشو",
            "slow" to "ارفع السرعة لمعدل مقابلة طبيعي",
            "missed" to "غطي كل نقاط التقييم",
        )

    private val drillEn =
        mapOf(
            "numbers" to "Redo the question and put one rate, one lot size and one date in it.",
            "sampling" to "Say \"AQL 1.0, level II, 80 pieces from a 1,200 lot\" until it is automatic.",
            "we" to "Redo it in the first person: what you decided, who you told, what changed.",
            "short" to "Situation, what you did, the result. Nothing else.",
            "long" to "Three sentences: the problem, the action, the number.",
            "fillers" to "Redo it with a silent two-second pause instead of \"um\".",
            "pauses" to "Replay the answer and hold the stop for two seconds without a sound.",
            "slow" to "Redo it at 120 words a minute, timed on the phone.",
            "missed" to "Answer again and tick each rubric point as you say it.",
        )

    private val drillAr =
        mapOf(
            "numbers" to "عيد السؤال وحط رقم معدل وحجم lot وتاريخ.",
            "sampling" to "قول \"AQL 1.0، مستوى II، 80 قطعة من lot 1200\" لحد ما تبقى تلقائية.",
            "we" to "عيدها بصيغة المتكلم: إنت قررت إيه، قلت لمين، إيه اللي اتغير.",
            "short" to "الموقف، اللي عملته، النتيجة. مش أكتر.",
            "long" to "تلات جمل: المشكلة، الإجراء، الرقم.",
            "fillers" to "عيدها بسكوت ثانيتين بدل \"يعني\".",
            "pauses" to "عيدها وخلي الوقفة ثانيتين من غير صوت.",
            "slow" to "عيدها على 120 كلمة في الدقيقة، متوقتة على الموبايل.",
            "missed" to "جاوب تاني وعلّم على كل نقطة وإنت بتقولها.",
        )

    fun build(role: String, turns: List<SpokenTurn>, weaknesses: List<Weakness>, now: Long): TwoWeekPlan {
        val weak = weaknesses.ifEmpty {
            listOf(Weakness("numbers", "No number anywhere", "مفيش أرقام", 1, "", emptyList()))
        }
        // Redo the answers that scored lowest first; the same question is never asked twice in a day.
        val weakest =
            turns
                .filter { it.last != null }
                .sortedBy { it.last!!.score }
                .map { it.qid }
        val days = mutableListOf<PlanDay>()
        for (d in 1..14) {
            val w = weak[(d - 1) % weak.size]
            val focus = focusEn[w.kind] ?: w.label
            val focusA = focusAr[w.kind] ?: w.labelAr
            val qs = listOf(weakest[(d - 1) % weakest.size.coerceAtLeast(1)], weakest[(d) % weakest.size.coerceAtLeast(1)]).distinct()
            days.add(
                PlanDay(
                    day = d,
                    focus = focus,
                    focusAr = focusA,
                    questions = qs,
                    drill = drillEn[w.kind] ?: "Redo the question with the fix in mind.",
                )
            )
        }
        return TwoWeekPlan(now, role, days)
    }

    fun drillArFor(day: PlanDay): String =
        drillAr.entries.firstOrNull { day.drill.startsWith(it.value.take(12)) }?.value ?: day.drill
}

object PlanStore {
    const val PATH = "plan/v1"
    /** The document's schema this code writes. Version 1 was the pre-envelope 0.30-0.32 shape. */
    const val VERSION = 2

    /** A plan can be absent, so this document's value is nullable; everything else is the layer's. */
    private val codec =
        object : Codec<TwoWeekPlan?> {
            override val path = PATH

            override val version = VERSION

            override fun read(body: JSONObject): TwoWeekPlan? = parseRaw(body.toString())

            override fun write(value: TwoWeekPlan?): JSONObject =
                JSONObject(encodeRaw(value ?: TwoWeekPlan(0L, "iqc", emptyList())))

            override fun migrate(legacy: JSONObject): TwoWeekPlan? = parseRaw(legacy.toString())
        }

    /** The whole document, upgraded from an older one on the way. */
    fun parse(raw: String): TwoWeekPlan? =
        when (val loaded = Store.decode(codec, raw)) {
            is Load.Ok -> loaded.value
            else -> null
        }

    /** Reads the document through the store layer and writes back an upgraded one. */
    suspend fun load(repo: Repository): TwoWeekPlan? =
        Store.load(codec, { repo.draft(PATH) }, { repo.draft(PATH, it) })

    fun encode(value: TwoWeekPlan): String = Store.encode(codec, value)


    private fun parseRaw(raw: String): TwoWeekPlan? =
        runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("days") ?: return null
            val days = mutableListOf<PlanDay>()
            for (i in 0 until arr.length()) {
                val d = arr.optJSONObject(i) ?: continue
                days.add(
                    PlanDay(
                        day = d.optInt("day", i + 1),
                        focus = d.optString("focus"),
                        focusAr = d.optString("focusAr"),
                        questions = d.optJSONArray("questions")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
                        drill = d.optString("drill"),
                        done = d.optBoolean("done", false),
                    )
                )
            }
            TwoWeekPlan(o.optLong("at", 0L), o.optString("role", "iqc"), days)
        }.getOrNull()

    private fun encodeRaw(plan: TwoWeekPlan): String {
        val arr = JSONArray()
        plan.days.forEach { d ->
            arr.put(
                JSONObject()
                    .put("day", d.day)
                    .put("focus", d.focus)
                    .put("focusAr", d.focusAr)
                    .put("questions", JSONArray(d.questions))
                    .put("drill", d.drill)
                    .put("done", d.done)
            )
        }
        return JSONObject().put("at", plan.at).put("role", plan.role).put("days", arr).toString()
    }

    fun tick(plan: TwoWeekPlan, day: Int, done: Boolean): TwoWeekPlan =
        plan.copy(days = plan.days.map { if (it.day == day) it.copy(done = done) else it })
}
