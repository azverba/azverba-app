package com.qenglish.app

import com.qenglish.app.store.Legacy
import com.qenglish.app.store.Store
import org.json.JSONObject
import java.util.Locale

/**
 * Report: a month of incoming-inspection data, turned into the report management reads.
 *
 * The numbers are raw on purpose (inspected, defects, no rate): he has to work out the rate,
 * rank by it instead of by the raw count, name the supplier, the material and the defect, then
 * state the action and say it in two or three sentences for a management meeting. The ranking is
 * computed from the same numbers the screen shows, so the verdict can never drift from the data.
 */
data class MonthRow(
    val supplier: String,
    val supplierAr: String,
    val material: String,
    val materialAr: String,
    val inspected: Int,
    val defects: Int,
    val topDefect: String,
    val topDefectAr: String,
) {
    val rate: Double get() = if (inspected <= 0) 0.0 else defects * 100.0 / inspected
    val rateText: String get() = String.format(Locale.US, "%.2f%%", rate)
}

data class MonthReport(
    val id: String,
    val monthEn: String,
    val monthAr: String,
    val lineEn: String,
    val lineAr: String,
    val rows: List<MonthRow>,
    val actionEn: String,
    val actionAr: String,
)

/** What the numbers say, whatever he answered. */
data class MonthFacts(
    val worst: MonthRow,
    val most: MonthRow,
    val ranked: List<MonthRow>,
) {
    /** The trap worth teaching: the biggest count is not the worst rate. */
    val countIsNotWorst: Boolean get() = most.supplier != worst.supplier
}

data class ReportVerdict(
    val supplierRight: Boolean,
    val materialRight: Boolean,
    val defectRight: Boolean,
    val facts: MonthFacts,
) {
    val right: Boolean get() = supplierRight && materialRight && defectRight
}

/** The phone-side reading of his action line. */
data class ActionCheck(
    val concrete: Boolean,
    val found: List<String>,
    val missing: List<String>,
    val notes: List<String>,
    val words: Int,
)

/** The phone-side reading of the two or three sentences he would say in the meeting. */
data class SummaryCheck(
    val sentences: Int,
    val namedWorst: Boolean,
    val hasRate: Boolean,
    val hasAction: Boolean,
    val notes: List<String>,
    val words: Int,
) {
    val complete: Boolean get() = sentences in 2..3 && namedWorst && hasRate && hasAction
}

object ReportCoach {
    private val actionVerbs =
        listOf(
            "hold", "quarantine", "contain", "sort", "100%", "reject", "return", "rework", "replace",
            "corrective", "8d", "audit", "visit", "verify", "re-measure", "remeasure", "monitor",
            "stop", "block", "escalat", "train", "ask", "require", "request",
        )
    private val vague =
        listOf("improve", "better", "be careful", "pay attention", "more focus", "should", "must")

    fun facts(month: MonthReport): MonthFacts {
        val ranked = month.rows.sortedByDescending { it.rate }
        return MonthFacts(
            worst = ranked.first(),
            most = month.rows.maxByOrNull { it.defects } ?: ranked.first(),
            ranked = ranked,
        )
    }

    fun judge(month: MonthReport, supplier: String, material: String, defect: String): ReportVerdict {
        val f = facts(month)
        return ReportVerdict(
            supplierRight = supplier == f.worst.supplier,
            materialRight = material == f.worst.material,
            defectRight = defect == f.worst.topDefect,
            facts = f,
        )
    }

    fun checkAction(text: String): ActionCheck {
        val lower = " " + text.lowercase().replace("\n", " ") + " "
        val found = mutableListOf<String>()
        val missing = mutableListOf<String>()
        if (actionVerbs.any { lower.contains(it) }) found.add("an action on the lot or the supplier")
        else missing.add("an action on the lot or the supplier")
        if (text.any { it.isDigit() } || listOf("by ", "before", "date", "week", "month", "day", "today", "tomorrow", "next").any { lower.contains(it) })
            found.add("a scope or a date")
        else missing.add("a scope or a date")
        if (listOf("supplier", "they", "we ", "owner", "manager", "team", "al-nour", "epg", "delta", "labeltech", "connectco", "nile").any { lower.contains(it) })
            found.add("who does it")
        else missing.add("who does it")

        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val notes = mutableListOf<String>()
        if (words.size < 6) notes.add("Too short. Name the action, the scope and who does it.")
        if (missing.isNotEmpty() && vague.any { lower.contains(it) })
            notes.add("That is a wish, not an action. Management asks what happens to the next lot.")
        if (text.any { it.code in 0x0600..0x06FF }) notes.add("The action line is written in English.")
        if (missing.isEmpty() && words.size >= 6) notes.add("The action is concrete: something happens to the lot, to a named scope, by someone.")
        return ActionCheck(missing.isEmpty() && words.size >= 6, found, missing, notes, words.size)
    }

    fun checkSummary(month: MonthReport, text: String): SummaryCheck {
        val f = facts(month)
        val lower = " " + text.lowercase().replace("\n", " ") + " "
        // A rate like 2.50% must not be read as two sentences.
        val guarded = text.trim().replace(Regex("(\\d)\\.(\\d)"), "$1,$2")
        val sentences = Regex("[.!?]+").split(guarded).count { it.trim().split(Regex("\\s+")).size >= 3 }
        val named = lower.contains(f.worst.supplier.lowercase()) ||
            (f.worst.supplierAr.isNotEmpty() && text.contains(f.worst.supplierAr))
        val hasRate = Regex("\\d+([.,]\\d+)?\\s*(%|percent)").containsMatchIn(lower)
        val hasAction = actionVerbs.any { lower.contains(it) }
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val notes = mutableListOf<String>()
        if (sentences < 2) notes.add("One sentence is not a report. Say the finding, then the action.")
        if (sentences > 3) notes.add("Three sentences at most. Management stops reading after that.")
        if (!named) notes.add("Name the supplier with the worst rate.")
        if (!hasRate) notes.add("Give the rate as a number with a percent sign, not \"high\".")
        if (!hasAction) notes.add("End with what will be done, not with the finding alone.")
        if (text.any { it.code in 0x0600..0x06FF }) notes.add("The report line is written in English.")
        return SummaryCheck(sentences, named, hasRate, hasAction, notes, words.size)
    }

    /** The same facts, said the way a quality engineer says them to management. */
    fun modelSummary(month: MonthReport): String {
        val f = facts(month)
        val worst = f.worst
        val countLine =
            if (f.countIsNotWorst)
                "${f.most.supplier} had more defects in total (${f.most.defects}) but a lower rate of ${f.most.rateText}, so the rate decides the priority."
            else
                "${worst.supplier} also had the highest number of defects (${worst.defects}), so the count and the rate agree this month."
        return "${worst.supplier} had the worst defect rate in ${month.monthEn} at ${worst.rateText} on ${worst.material}, with ${worst.defects} defects in ${worst.inspected} pieces, mostly ${worst.topDefect.lowercase()}. " +
            countLine + " " + month.actionEn.replaceFirstChar { it.uppercase() } + "."
    }
}

/** One month he has written, kept on the phone beside the rest of his local work. */
data class MonthAnswer(
    val id: String,
    val supplier: String,
    val material: String,
    val defect: String,
    val action: String,
    val summary: String,
    val checked: Boolean,
    val right: Boolean,
    val at: Long,
)

object MonthStore {
    const val PATH = "report/v1"
    /** The document's schema this code writes. Version 1 was the pre-envelope 0.30-0.32 shape. */
    const val VERSION = 2

    private val codec = Legacy.codec(PATH, VERSION, ::parseRaw, ::encodeRaw)

    /** The whole document, upgraded from an older one on the way. */
    fun parse(raw: String): Map<String, MonthAnswer> = Legacy.valueOf(Store.decode(codec, raw), emptyMap())

    /** Reads the document through the store layer and writes back an upgraded one. */
    suspend fun load(repo: Repository): Map<String, MonthAnswer> =
        Store.load(codec, { repo.draft(PATH) }, { repo.draft(PATH, it) }) ?: emptyMap()

    fun encode(value: Map<String, MonthAnswer>): String = Store.encode(codec, value)


    private fun parseRaw(raw: String): Map<String, MonthAnswer> =
        runCatching {
            val answers = JSONObject(raw).optJSONObject("answers") ?: return emptyMap()
            val out = LinkedHashMap<String, MonthAnswer>()
            answers.keys().forEach { id ->
                val o = answers.optJSONObject(id) ?: return@forEach
                out[id] =
                    MonthAnswer(
                        id = id,
                        supplier = o.optString("supplier", ""),
                        material = o.optString("material", ""),
                        defect = o.optString("defect", ""),
                        action = o.optString("action", ""),
                        summary = o.optString("summary", ""),
                        checked = o.optBoolean("checked", false),
                        right = o.optBoolean("right", false),
                        at = o.optLong("at", 0L),
                    )
            }
            out
        }.getOrDefault(emptyMap())

    private fun encodeRaw(answers: Map<String, MonthAnswer>): String {
        val list = JSONObject()
        answers.values.forEach { a ->
            list.put(
                a.id,
                JSONObject()
                    .put("supplier", a.supplier)
                    .put("material", a.material)
                    .put("defect", a.defect)
                    .put("action", a.action)
                    .put("summary", a.summary)
                    .put("checked", a.checked)
                    .put("right", a.right)
                    .put("at", a.at),
            )
        }
        return JSONObject().put("version", 1).put("answers", list).toString()
    }

    fun written(answers: Map<String, MonthAnswer>) = answers.values.count { it.checked }

    fun correct(answers: Map<String, MonthAnswer>) = answers.values.count { it.checked && it.right }

    fun next(answers: Map<String, MonthAnswer>, months: List<MonthReport> = MONTH_REPORTS): MonthReport? =
        months.firstOrNull { answers[it.id]?.checked != true }
}

/**
 * Four months of his plant's data. In every month the supplier with the most defects is not the
 * one with the worst rate, because that is the mistake a monthly report cannot afford.
 */
val MONTH_REPORTS: List<MonthReport> =
    listOf(
        MonthReport(
            id = "2026-03",
            monthEn = "March 2026",
            monthAr = "مارس ٢٠٢٦",
            lineEn = "Incoming inspection, TV assembly · AQL 0.65, general level II",
            lineAr = "فحص الوارد، خط تجميع التلفزيونات · AQL 0.65، مستوى II",
            rows =
                listOf(
                    MonthRow("EPG (in-house)", "EPG (داخلي)", "Mainboard", "البوردة الرئيسية", 4_800, 96, "Solder bridge", "كوبري لحام"),
                    MonthRow("Al-Nour", "النور", "Painted metal back cover", "الغطا المعدني المطلي", 1_200, 30, "Paint scratch", "خدش الدهان"),
                    MonthRow("Delta Plastics", "دلتا للبلاستيك", "Front frame", "الفريم الأمامي", 1_500, 18, "Flash", "زوائد"),
                    MonthRow("LabelTech", "ليبل تك", "Rating label", "ليبل المواصفات", 800, 4, "Print misregistration", "انزياح الطباعة"),
                    MonthRow("ConnectCo", "كونكت كو", "Connector housing", "بيت الموصل", 1_000, 6, "Terminal push-back", "رجوع الطرف"),
                    MonthRow("Nile Metal", "النيل للمعادن", "Metal bracket", "كتيفة معدنية", 900, 9, "Bent edge", "حرف متبعج"),
                ),
            actionEn = "hold the next two Al-Nour lots for a 100% sort and ask for a paint-process corrective action with a date",
            actionAr = "نعلّق لوطي النور الجايين لفرز ١٠٠٪ ونطلب إجراء تصحيحي لعملية الدهان بميعاد",
        ),
        MonthReport(
            id = "2026-04",
            monthEn = "April 2026",
            monthAr = "أبريل ٢٠٢٦",
            lineEn = "Incoming inspection, TV assembly · AQL 0.65, general level II",
            lineAr = "فحص الوارد، خط تجميع التلفزيونات · AQL 0.65، مستوى II",
            rows =
                listOf(
                    MonthRow("EPG (in-house)", "EPG (داخلي)", "Mainboard", "البوردة الرئيسية", 3_600, 54, "Cold joint", "لحام بارد"),
                    MonthRow("Al-Nour", "النور", "Painted metal back cover", "الغطا المعدني المطلي", 900, 27, "Paint run", "سيلان الدهان"),
                    MonthRow("Delta Plastics", "دلتا للبلاستيك", "Front frame", "الفريم الأمامي", 1_800, 36, "Short shot", "نقص حقن"),
                    MonthRow("LabelTech", "ليبل تك", "Rating label", "ليبل المواصفات", 600, 3, "Illegible date code", "كود تاريخ غير مقروء"),
                    MonthRow("ConnectCo", "كونكت كو", "Connector housing", "بيت الموصل", 1_200, 18, "Bent pin", "طرف معوج"),
                    MonthRow("Nile Metal", "النيل للمعادن", "Metal bracket", "كتيفة معدنية", 1_000, 5, "Bent edge", "حرف متبعج"),
                ),
            actionEn = "ask Al-Nour for the paint-line parameters and re-measure the next lot before release",
            actionAr = "نطلب من النور بارامترات خط الدهان ونعيد قياس اللوط الجاي قبل الإفراج",
        ),
        MonthReport(
            id = "2026-05",
            monthEn = "May 2026",
            monthAr = "مايو ٢٠٢٦",
            lineEn = "Incoming inspection, TV assembly · AQL 0.65, general level II",
            lineAr = "فحص الوارد، خط تجميع التلفزيونات · AQL 0.65، مستوى II",
            rows =
                listOf(
                    MonthRow("EPG (in-house)", "EPG (داخلي)", "Mainboard", "البوردة الرئيسية", 1_600, 56, "Solder bridge", "كوبري لحام"),
                    MonthRow("Al-Nour", "النور", "Painted metal back cover", "الغطا المعدني المطلي", 3_000, 60, "Paint scratch", "خدش الدهان"),
                    MonthRow("Delta Plastics", "دلتا للبلاستيك", "Front frame", "الفريم الأمامي", 1_000, 25, "Flash", "زوائد"),
                    MonthRow("LabelTech", "ليبل تك", "Rating label", "ليبل المواصفات", 500, 2, "Missing field", "بيان ناقص"),
                    MonthRow("ConnectCo", "كونكت كو", "Connector housing", "بيت الموصل", 800, 8, "Terminal push-back", "رجوع الطرف"),
                ),
            actionEn = "open an 8D with EPG for the solder bridges and hold the next two mainboard lots",
            actionAr = "نفتح 8D مع EPG على كوبري اللحام ونعلّق لوطي البوردات الجايين",
        ),
        MonthReport(
            id = "2026-06",
            monthEn = "June 2026",
            monthAr = "يونيو ٢٠٢٦",
            lineEn = "Incoming inspection, TV assembly · AQL 0.65, general level II",
            lineAr = "فحص الوارد، خط تجميع التلفزيونات · AQL 0.65، مستوى II",
            rows =
                listOf(
                    MonthRow("EPG (in-house)", "EPG (داخلي)", "Mainboard", "البوردة الرئيسية", 2_400, 55, "Wrong component", "مكون غلط"),
                    MonthRow("Al-Nour", "النور", "Painted metal back cover", "الغطا المعدني المطلي", 1_500, 24, "Dust in the paint", "غبار في الدهان"),
                    MonthRow("Delta Plastics", "دلتا للبلاستيك", "Front frame", "الفريم الأمامي", 2_000, 50, "Warping", "التواء"),
                    MonthRow("LabelTech", "ليبل تك", "Rating label", "ليبل المواصفات", 700, 7, "Print misregistration", "انزياح الطباعة"),
                    MonthRow("ConnectCo", "كونكت كو", "Connector housing", "بيت الموصل", 1_600, 16, "Missing seal", "سيل ناقص"),
                    MonthRow("Nile Metal", "النيل للمعادن", "Metal bracket", "كتيفة معدنية", 1_200, 6, "Bent edge", "حرف متبعج"),
                ),
            actionEn = "ask Delta Plastics to correct the mould temperature and verify the next lot with a dimensional check",
            actionAr = "نطلب من دلتا تصحيح حرارة القالب والتحقق من اللوط الجاي بقياس الأبعاد",
        ),
    )

val MONTH_SUPPLIERS: List<Pair<String, String>> = MONTH_REPORTS.flatMap { m -> m.rows.map { it.supplier to it.supplierAr } }.distinct()
