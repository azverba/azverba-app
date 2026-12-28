package com.qenglish.app

import com.qenglish.app.store.Legacy
import com.qenglish.app.store.Store
import org.json.JSONObject

/**
 * Inspect: real incoming-inspection decisions from a TV / appliance plant.
 *
 * Every scenario is the shape of his working day: a lot arrives, the standard sets the limit,
 * the sample shows something, and he has to decide accept / reject / hold, name the defect and
 * write the NCR line in English. The judgement is checked on the phone against the standard
 * written into the scenario; the English correction uses the app's existing free AI, and the
 * on-phone check stands when that is unavailable. Nothing here is uploaded.
 */
enum class InspectDecision(val key: String, val en: String, val ar: String) {
    ACCEPT("accept", "Accept", "اقبل"),
    REJECT("reject", "Reject", "ارفض"),
    HOLD("hold", "Hold", "علّق");

    companion object {
        fun of(key: String): InspectDecision? = values().firstOrNull { it.key == key }
    }
}

/** One name he can give the defect. Exactly one per scenario is the right name. */
data class DefectName(val key: String, val en: String, val ar: String, val right: Boolean = false)

/**
 * A lot on the bench. The fields are the four things an inspection record needs: what arrived,
 * what the standard says, what the sample showed, and what the right decision was.
 */
data class InspectScenario(
    val id: String,
    val familyEn: String,
    val familyAr: String,
    val partEn: String,
    val partAr: String,
    val arrivedEn: String,
    val arrivedAr: String,
    val standardEn: String,
    val standardAr: String,
    val observedEn: String,
    val observedAr: String,
    val decision: InspectDecision,
    val defects: List<DefectName>,
    val whyEn: String,
    val whyAr: String,
    val ncrModel: String,
    val sourceEn: String,
    val sourceAr: String,
    /** Words that show the line names the part, and the lot, without hard-coding his wording. */
    val partWords: List<String>,
    val lotWord: String,
    val requirementWords: List<String>,
) {
    val rightDefect: DefectName get() = defects.first { it.right }
}

/** What the standard says about his decision and the name he gave the defect. */
data class InspectVerdict(
    val decisionRight: Boolean,
    val defectRight: Boolean,
    val correctDecision: InspectDecision,
    val correctDefect: DefectName,
    val whyEn: String,
    val whyAr: String,
) {
    val right: Boolean get() = decisionRight && defectRight
}

/** The on-phone reading of the NCR line: what it covers, what it leaves out, what to tighten. */
data class NcrCheck(
    val found: List<String>,
    val missing: List<String>,
    val notes: List<String>,
    val words: Int,
)

object InspectCoach {
    private val dispositions =
        listOf("reject", "rejected", "hold", "on hold", "accepted", "accept", "quarantine", "return", "release", "pending")

    fun judge(scenario: InspectScenario, decision: InspectDecision?, defectKey: String): InspectVerdict =
        InspectVerdict(
            decisionRight = decision == scenario.decision,
            defectRight = defectKey == scenario.rightDefect.key,
            correctDecision = scenario.decision,
            correctDefect = scenario.rightDefect,
            whyEn = scenario.whyEn,
            whyAr = scenario.whyAr,
        )

    /**
     * The phone-side check of the NCR line. No AI, no upload: it looks for the facts an NCR
     * cannot be argued with when it is missing, the way an inspector reads it at the bench.
     */
    fun checkNcr(scenario: InspectScenario, text: String): NcrCheck {
        val lower = " " + text.lowercase().replace("\n", " ") + " "
        val found = mutableListOf<String>()
        val missing = mutableListOf<String>()

        fun has(any: List<String>) = any.any { lower.contains(it) }

        if (has(scenario.partWords)) found.add("the part") else missing.add("the part")
        if (lower.contains(scenario.lotWord.lowercase())) found.add("the lot number")
        else missing.add("the lot number")
        if (text.any { it.isDigit() }) found.add("a quantity or a count") else missing.add("a quantity or a count")
        if (has(scenario.requirementWords)) found.add("the requirement it breaks") else missing.add("the requirement it breaks")
        if (has(dispositions)) found.add("the disposition") else missing.add("the disposition")

        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val notes = mutableListOf<String>()
        if (words.size < 20) notes.add("Too short for an NCR line. Name the lot, the sample, the defect count, the requirement and the disposition.")
        if (words.size > 110) notes.add("Long for an NCR line. An inspector reads the first three lines; keep the facts and cut the rest.")
        if (text.any { it.code in 0x0600..0x06FF }) notes.add("The NCR line is written in English only. Keep the Arabic for your own notes.")
        if (missing.isEmpty() && words.size >= 20) notes.add("Every fact is there. Read it once as the supplier will read it.")
        return NcrCheck(found, missing, notes, words.size)
    }
}

/** One inspected scenario as it is kept on the phone, keyed to the signed-in account. */
data class InspectAnswer(
    val id: String,
    val decision: String,
    val defect: String,
    val ncr: String,
    val checked: Boolean,
    val right: Boolean,
    val at: Long,
)

object InspectStore {
    const val PATH = "inspect/v1"
    /** The document's schema this code writes. Version 1 was the pre-envelope 0.30-0.32 shape. */
    const val VERSION = 2

    private val codec = Legacy.codec(PATH, VERSION, ::parseRaw, ::encodeRaw)

    /** The whole document, upgraded from an older one on the way. */
    fun parse(raw: String): Map<String, InspectAnswer> = Legacy.valueOf(Store.decode(codec, raw), emptyMap())

    /** Reads the document through the store layer and writes back an upgraded one. */
    suspend fun load(repo: Repository): Map<String, InspectAnswer> =
        Store.load(codec, { repo.draft(PATH) }, { repo.draft(PATH, it) }) ?: emptyMap()

    fun encode(value: Map<String, InspectAnswer>): String = Store.encode(codec, value)


    private fun parseRaw(raw: String): Map<String, InspectAnswer> =
        runCatching {
            val root = JSONObject(raw)
            val answers = root.optJSONObject("answers") ?: return emptyMap()
            val out = LinkedHashMap<String, InspectAnswer>()
            answers.keys().forEach { id ->
                val o = answers.optJSONObject(id) ?: return@forEach
                out[id] =
                    InspectAnswer(
                        id = id,
                        decision = o.optString("decision", ""),
                        defect = o.optString("defect", ""),
                        ncr = o.optString("ncr", ""),
                        checked = o.optBoolean("checked", false),
                        right = o.optBoolean("right", false),
                        at = o.optLong("at", 0L),
                    )
            }
            out
        }.getOrDefault(emptyMap())

    private fun encodeRaw(answers: Map<String, InspectAnswer>): String {
        val root = JSONObject().put("version", 1)
        val list = JSONObject()
        answers.values.forEach { a ->
            list.put(
                a.id,
                JSONObject()
                    .put("decision", a.decision)
                    .put("defect", a.defect)
                    .put("ncr", a.ncr)
                    .put("checked", a.checked)
                    .put("right", a.right)
                    .put("at", a.at),
            )
        }
        return root.put("answers", list).toString()
    }

    fun inspected(answers: Map<String, InspectAnswer>) = answers.values.count { it.checked }

    fun correct(answers: Map<String, InspectAnswer>) = answers.values.count { it.checked && it.right }

    /** The next lot he has not decided yet, in the order the families appear. */
    fun next(
        answers: Map<String, InspectAnswer>,
        scenarios: List<InspectScenario> = INSPECT_SCENARIOS,
    ): InspectScenario? = scenarios.firstOrNull { answers[it.id]?.checked != true }
}

private fun right(key: String, en: String, ar: String) = DefectName(key, en, ar, right = true)

/**
 * Ten lots: the five families he inspects (painted metal covers, PCBA, labels, plastic, connectors),
 * each with the sampling plan for its lot size at AQL 0.65 / general level II, so the accept and
 * reject numbers match ISO 2859-1 for that lot.
 */
val INSPECT_SCENARIOS: List<InspectScenario> =
    listOf(
        InspectScenario(
            id = "mbc-scratch",
            familyEn = "Painted metal back cover",
            familyAr = "الغطا المعدني المطلي",
            partEn = "Painted metal back cover, 55-inch TV, matte black",
            partAr = "غطا معدني مطلي، تلفزيون ٥٥ بوصة، أسود مطفي",
            arrivedEn = "Lot LN-2412 · 1,000 pcs from a local supplier · AQL 0.65, general inspection level II → sample 80, accept 1, reject 2.",
            arrivedAr = "لوط LN-2412 · ١٠٠٠ قطعة من مورد محلي · AQL 0.65، مستوى التفتيش العام II ← عينة ٨٠، اقبل ١، ارفض ٢.",
            standardEn = "WI-QA-01, item 7: on the visible A-surface, a scratch longer than 5 mm, or any scratch that catches a fingernail, is a major defect. A hairline under 5 mm is minor.",
            standardAr = "WI-QA-01، بند ٧: على السطح الظاهر A، أي خدش أطول من ٥ مم أو أي خدش بيمسك فيه الظفر عيب major. الخدش الشعري أقل من ٥ مم عيب minor.",
            observedEn = "3 covers in the sample of 80 have a 12–15 mm scratch on the A-surface, and the nail catches in it. The rest of the sample is clean.",
            observedAr = "٣ قطع في العينة (٨٠) فيها خدش ١٢–١٥ مم على السطح A، والظفر بيمسك فيه. باقي العينة سليم.",
            decision = InspectDecision.REJECT,
            defects =
                listOf(
                    right("scratch", "Scratch on the A-surface", "خدش على السطح A"),
                    DefectName("sag", "Paint run (sag)", "سيلان الدهان"),
                    DefectName("dust", "Dust under the paint", "غبار تحت الدهان"),
                    DefectName("dent", "Dent from handling", "انبعاج من المناولة"),
                ),
            whyEn = "3 major defects against an accept number of 1: the lot fails. Each scratch is major because it is longer than 5 mm and the nail catches in it.",
            whyAr = "٣ عيوب major مقابل رقم قبول ١: اللوط مرفوض. كل خدش major لأنه أطول من ٥ مم والظفر بيمسك فيه.",
            ncrModel = "During incoming inspection of lot LN-2412 (1,000 painted metal back covers, sample 80, AQL 0.65 level II), 3 covers showed a 12–15 mm scratch on the A-surface that catches a fingernail. WI-QA-01 item 7 allows no scratch longer than 5 mm, so these are major defects. The lot is rejected and held for your containment and replacement plan.",
            sourceEn = "WI-QA-01 · ISO 2859-1, AQL 0.65, level II",
            sourceAr = "WI-QA-01 · ISO 2859-1، AQL 0.65، مستوى II",
            partWords = listOf("cover", "back cover"),
            lotWord = "LN-2412",
            requirementWords = listOf("wi-qa-01", "5 mm", "wi ", "work instruction", "requirement"),
        ),
        InspectScenario(
            id = "mbc-thickness",
            familyEn = "Painted metal back cover",
            familyAr = "الغطا المعدني المطلي",
            partEn = "Painted metal back cover, 65-inch TV, matte black",
            partAr = "غطا معدني مطلي، تلفزيون ٦٥ بوصة، أسود مطفي",
            arrivedEn = "Lot LN-2431 · 600 pcs · AQL 0.65, level II → sample 80, accept 1, reject 2.",
            arrivedAr = "لوط LN-2431 · ٦٠٠ قطعة · AQL 0.65، مستوى II ← عينة ٨٠، اقبل ١، ارفض ٢.",
            standardEn = "WI-QA-01, item 9: paint thickness on the A-surface must be 25–35 µm. Below 25 µm the coating will not hold the salt-spray requirement.",
            standardAr = "WI-QA-01، بند ٩: سمك الدهان على السطح A لازم يكون ٢٥–٣٥ ميكرون. أقل من ٢٥ ميكرون الطبقة مش هتصمد في اختبار الرش الملحي.",
            observedEn = "Visual inspection of 80 covers: no defect. Thickness gauge on 5 covers: 18, 20, 22, 21, 34 µm.",
            observedAr = "الفحص البصري لـ٨٠ قطعة: مفيش عيب. جهاز السمك على ٥ قطع: ١٨، ٢٠، ٢٢، ٢١، ٣٤ ميكرون.",
            decision = InspectDecision.REJECT,
            defects =
                listOf(
                    right("thickness", "Paint thickness below 25 µm", "سمك الدهان أقل من ٢٥ ميكرون"),
                    DefectName("edge-thin", "Thin paint on one edge", "دهان خفيف على حرف واحد"),
                    DefectName("adhesion", "Poor paint adhesion", "التصاق ضعيف للدهان"),
                    DefectName("gloss", "Gloss out of range", "لمعان خارج المدى"),
                ),
            whyEn = "A measured characteristic fails on 4 of 5 readings. The visual sample passing does not matter: the coating is under the 25 µm minimum, so the lot is rejected.",
            whyAr = "خاصية مقاسة فشلت في ٤ قراءات من ٥. نجاح الفحص البصري مش مهم: الطبقة أقل من ٢٥ ميكرون، فاللوط مرفوض.",
            ncrModel = "In lot LN-2431 (600 painted metal back covers, sample 80) the visual check was clean, but paint thickness measured 18–22 µm on 4 of 5 covers against the 25–35 µm in WI-QA-01 item 9. The lot does not meet the coating requirement and is rejected. Please confirm your process check and the replacement plan.",
            sourceEn = "WI-QA-01 · measured characteristic, 5 readings",
            sourceAr = "WI-QA-01 · خاصية مقاسة، ٥ قراءات",
            partWords = listOf("cover", "back cover"),
            lotWord = "LN-2431",
            requirementWords = listOf("wi-qa-01", "25", "µm", "micron", "thickness", "requirement"),
        ),
        InspectScenario(
            id = "mbc-orange-peel",
            familyEn = "Painted metal back cover",
            familyAr = "الغطا المعدني المطلي",
            partEn = "Painted metal back cover, 55-inch TV, matte black",
            partAr = "غطا معدني مطلي، تلفزيون ٥٥ بوصة، أسود مطفي",
            arrivedEn = "Lot LN-2440 · 1,200 pcs · AQL 0.65, level II → sample 125, accept 2, reject 3.",
            arrivedAr = "لوط LN-2440 · ١٢٠٠ قطعة · AQL 0.65، مستوى II ← عينة ١٢٥، اقبل ٢، ارفض ٣.",
            standardEn = "WI-QA-01, item 11: light orange peel is acceptable while it stays inside the approved boundary sample and gloss measures 85–95 GU. Texture beyond the boundary sample is a minor defect.",
            standardAr = "WI-QA-01، بند ١١: قشرة البرتقال الخفيفة مقبولة طول ما هي جوه عينة الحد المعتمدة واللمعان ٨٥–٩٥ GU. الملمس الأكتر من عينة الحد عيب minor.",
            observedEn = "2 covers with light orange peel inside the boundary sample. Gloss on 5 covers: 88, 90, 87, 89, 91 GU. No scratch, no run.",
            observedAr = "قطعتين بقشرة برتقال خفيفة جوه عينة الحد. اللمعان على ٥ قطع: ٨٨، ٩٠، ٨٧، ٨٩، ٩١ GU. مفيش خدش ولا سيلان.",
            decision = InspectDecision.ACCEPT,
            defects =
                listOf(
                    right("peel-in-limit", "Light orange peel within the boundary sample", "قشرة برتقال خفيفة جوه عينة الحد"),
                    DefectName("sag", "Paint run (sag)", "سيلان الدهان"),
                    DefectName("contamination", "Contamination in the paint", "شوائب في الدهان"),
                    DefectName("gloss-low", "Gloss below 85 GU", "لمعان أقل من ٨٥ GU"),
                ),
            whyEn = "2 minor defects equal the accept number 2, and gloss is inside 85–95 GU. Accept the lot and record the finding.",
            whyAr = "٢ عيوب minor تساوي رقم القبول ٢، واللمعان جوه ٨٥–٩٥ GU. اقبل اللوط وسجل الملاحظة.",
            ncrModel = "In lot LN-2440 (1,200 painted metal back covers, sample 125, AQL 0.65 level II), 2 covers showed light orange peel inside the approved boundary sample and gloss measured 87–91 GU. Both are within WI-QA-01 item 11, so the lot is accepted with the finding recorded.",
            sourceEn = "WI-QA-01 · boundary sample and gloss",
            sourceAr = "WI-QA-01 · عينة الحد واللمعان",
            partWords = listOf("cover", "back cover"),
            lotWord = "LN-2440",
            requirementWords = listOf("wi-qa-01", "85", "boundary", "limit", "requirement"),
        ),
        InspectScenario(
            id = "pcba-bridge",
            familyEn = "PCBA",
            familyAr = "بوردة إلكترونية",
            partEn = "Mainboard for a 43-inch TV, SMT line, lead-free",
            partAr = "بوردة رئيسية لتلفزيون ٤٣ بوصة، خط SMT، خالي من الرصاص",
            arrivedEn = "Lot PCB-1188 · 800 mainboards · AQL 0.65, level II → sample 80, accept 1, reject 2.",
            arrivedAr = "لوط PCB-1188 · ٨٠٠ بوردة · AQL 0.65، مستوى II ← عينة ٨٠، اقبل ١، ارفض ٢.",
            standardEn = "IPC-A-610 Class 2: a solder bridge between adjacent pins is not permitted at any sample size. It is a short circuit, so it is a critical defect with zero acceptance.",
            standardAr = "IPC-A-610 Class 2: كوبري لحام بين أطراف متجاورة ممنوع في أي حجم عينة. ده قصر كهربائي، يعني عيب critical بقبول صفر.",
            observedEn = "1 board in the sample of 80 has a solder bridge between two pins of U12 at 0.5 mm pitch, confirmed under 10× magnification.",
            observedAr = "بوردة واحدة في عينة ٨٠ فيها كوبري لحام بين طرفين في U12 بمسافة ٠٫٥ مم، متأكد تحت تكبير ١٠×.",
            decision = InspectDecision.REJECT,
            defects =
                listOf(
                    right("bridge", "Solder bridge between adjacent pins", "كوبري لحام بين أطراف متجاورة"),
                    DefectName("insufficient", "Insufficient solder", "لحام غير كافي"),
                    DefectName("cold", "Cold joint", "لحام بارد"),
                    DefectName("ball", "Solder ball", "كرة لحام"),
                ),
            whyEn = "A bridge is a critical defect: zero acceptance, whatever the AQL accept number says. One board rejects the lot.",
            whyAr = "الكوبري عيب critical: قبول صفر، مهما كان رقم القبول في AQL. بوردة واحدة ترفض اللوط.",
            ncrModel = "In lot PCB-1188 (800 mainboards, sample 80, AQL 0.65 level II), 1 board showed a solder bridge between two pins of U12 at 0.5 mm pitch, confirmed at 10×. IPC-A-610 Class 2 does not permit a bridge, so this is a critical defect and the lot is rejected. Please confirm containment, your rework control and the inspection step that missed it.",
            sourceEn = "IPC-A-610 Class 2 · zero acceptance",
            sourceAr = "IPC-A-610 Class 2 · قبول صفر",
            partWords = listOf("board", "mainboard", "pcba"),
            lotWord = "PCB-1188",
            requirementWords = listOf("ipc-a-610", "class 2", "ipc", "requirement", "not permitted"),
        ),
        InspectScenario(
            id = "pcba-cold-joint",
            familyEn = "PCBA",
            familyAr = "بوردة إلكترونية",
            partEn = "Power board for a 55-inch TV, wave-soldered through-hole",
            partAr = "بوردة باور لتلفزيون ٥٥ بوصة، لحام موجي للمكونات المخترقة",
            arrivedEn = "Lot PCB-1195 · 500 boards · AQL 0.65, level II → sample 50, accept 1, reject 2.",
            arrivedAr = "لوط PCB-1195 · ٥٠٠ بوردة · AQL 0.65، مستوى II ← عينة ٥٠، اقبل ١، ارفض ٢.",
            standardEn = "IPC-A-610 Class 2: the solder fillet must cover at least 75% of the pad height. A dull, rounded joint with no fillet to the toe is a defect.",
            standardAr = "IPC-A-610 Class 2: اللحام لازم يغطي ٧٥٪ على الأقل من ارتفاع الباد. اللحام المطفي المدور اللي مش واصل للطرف عيب.",
            observedEn = "2 boards with a cold joint on R33: dull, rounded, no fillet to the toe. The rest of the sample is clean.",
            observedAr = "بوردتين فيهم لحام بارد على R33: مطفي، مدور، ومش واصل للطرف. باقي العينة سليم.",
            decision = InspectDecision.REJECT,
            defects =
                listOf(
                    right("cold", "Cold joint (no fillet to the toe)", "لحام بارد (مفيش لحام للطرف)"),
                    DefectName("excess", "Excess solder", "لحام زيادة"),
                    DefectName("lifted", "Lifted pad", "باد مرفوع"),
                    DefectName("wrong-part", "Wrong component", "مكون غلط"),
                ),
            whyEn = "2 defects equal the reject number 2 for a sample of 50, so the lot fails. A cold joint is also an intermittent-failure risk in the field.",
            whyAr = "٢ عيوب تساوي رقم الرفض ٢ لعينة ٥٠، فاللوط مرفوض. اللحام البارد كمان خطر فشل متقطع في التشغيل.",
            ncrModel = "In lot PCB-1195 (500 power boards, sample 50, AQL 0.65 level II), 2 boards showed a cold joint on R33 with no fillet to the toe, against IPC-A-610 Class 2. Two defects reach the reject number for this sample, so the lot is rejected and held for your analysis.",
            sourceEn = "IPC-A-610 Class 2 · fillet coverage",
            sourceAr = "IPC-A-610 Class 2 · تغطية اللحام",
            partWords = listOf("board", "power board", "pcba"),
            lotWord = "PCB-1195",
            requirementWords = listOf("ipc-a-610", "class 2", "75", "fillet", "requirement"),
        ),
        InspectScenario(
            id = "pcba-coc",
            familyEn = "PCBA",
            familyAr = "بوردة إلكترونية",
            partEn = "Mainboard for a 32-inch TV, new supplier",
            partAr = "بوردة رئيسية لتلفزيون ٣٢ بوصة، مورد جديد",
            arrivedEn = "Lot PCB-1201 · 2,000 boards · AQL 0.65, level II → sample 125, accept 2, reject 3.",
            arrivedAr = "لوط PCB-1201 · ٢٠٠٠ بوردة · AQL 0.65، مستوى II ← عينة ١٢٥، اقبل ٢، ارفض ٣.",
            standardEn = "Every lot must arrive with the certificate of conformity and the RoHS declaration. Without them the lot stays on hold, whatever the inspection result.",
            standardAr = "كل لوط لازم يوصل بشهادة المطابقة وإقرار RoHS. من غيرهم اللوط يفضل معلق، مهما كانت نتيجة الفحص.",
            observedEn = "No visual defect in the sample of 125. The carton has no certificate, and the supplier says it will send it tomorrow.",
            observedAr = "مفيش عيب بصري في عينة ١٢٥. الكرتونة مفيهاش شهادة، والمورد بيقول هيبعتها بكرة.",
            decision = InspectDecision.HOLD,
            defects =
                listOf(
                    right("no-coc", "Missing certificate of conformity", "شهادة المطابقة ناقصة"),
                    DefectName("visual", "Visual defects above the limit", "عيوب بصرية أكتر من الحد"),
                    DefectName("wrong-pn", "Wrong part number", "رقم القطعة غلط"),
                    DefectName("packaging", "Damaged packaging", "تغليف تالف"),
                ),
            whyEn = "Nothing is wrong with the parts, so rejecting is wrong; the record is incomplete, so accepting is wrong. Hold the lot until the certificate arrives.",
            whyAr = "مفيش عيب في القطع، فالرفض غلط؛ والسجل ناقص، فالقبول غلط. علّق اللوط لحد ما الشهادة توصل.",
            ncrModel = "Lot PCB-1201 (2,000 mainboards, sample 125) passed the visual inspection with no defect, but it arrived without the certificate of conformity and the RoHS declaration. The lot is on hold until both documents arrive; no release before that.",
            sourceEn = "Supplier document requirement · lot record",
            sourceAr = "متطلب مستندات المورد · سجل اللوط",
            partWords = listOf("board", "mainboard", "lot"),
            lotWord = "PCB-1201",
            requirementWords = listOf("certificate", "coc", "rohs", "declaration", "document", "requirement"),
        ),
        InspectScenario(
            id = "label-offset",
            familyEn = "Labels and packaging",
            familyAr = "الليبل والتغليف",
            partEn = "Rating label rolls for the 43-inch model",
            partAr = "رولات ليبل المواصفات لموديل ٤٣ بوصة",
            arrivedEn = "Lot LBL-0455 · 200 rolls of rating labels · AQL 0.65, level II → sample 32, accept 0, reject 1.",
            arrivedAr = "لوط LBL-0455 · ٢٠٠ رول ليبل مواصفات · AQL 0.65، مستوى II ← عينة ٣٢، اقبل ٠، ارفض ١.",
            standardEn = "The print may move up to ±1 mm from nominal. Every field must stay inside the label border and stay readable at 300 mm.",
            standardAr = "الطباعة ممكن تتحرك لحد ±١ مم من الوضع الأصلي. كل البيانات تفضل جوه حدود الليبل ومقروءة من ٣٠٠ مم.",
            observedEn = "1 label of 32 has the print 0.6 mm off centre. All fields are inside the border and readable, and the date code matches the carton.",
            observedAr = "ليبل واحد من ٣٢ الطباعة متزحزحة ٠٫٦ مم عن المركز. كل البيانات جوه الحد ومقروءة، وكود التاريخ مطابق للكرتونة.",
            decision = InspectDecision.ACCEPT,
            defects =
                listOf(
                    right("offset", "Print misregistration within ±1 mm", "انزياح طباعة في حدود ±١ مم"),
                    DefectName("outside", "Print outside the label border", "طباعة خارج حدود الليبل"),
                    DefectName("illegible", "Illegible date code", "كود تاريخ غير مقروء"),
                    DefectName("missing-field", "Missing field on the label", "بيان ناقص على الليبل"),
                ),
            whyEn = "0.6 mm is inside the ±1 mm tolerance, so it is not a defect. Zero defects in 32 samples: accept.",
            whyAr = "٠٫٦ مم جوه سماحية ±١ مم، فمش عيب. صفر عيوب في عينة ٣٢: اقبل.",
            ncrModel = "In lot LBL-0455 (200 rolls of rating labels, sample 32, AQL 0.65 level II), 1 label showed print 0.6 mm off centre, inside the ±1 mm tolerance, with every field readable and the date code matching the carton. No defect was found and the lot is accepted.",
            sourceEn = "Label print tolerance · date code against the carton",
            sourceAr = "سماحية طباعة الليبل · كود التاريخ مقابل الكرتونة",
            partWords = listOf("label", "labels", "roll"),
            lotWord = "LBL-0455",
            requirementWords = listOf("±1 mm", "tolerance", "1 mm", "requirement", "readable"),
        ),
        InspectScenario(
            id = "pack-crushed",
            familyEn = "Labels and packaging",
            familyAr = "الليبل والتغليف",
            partEn = "Pallet of 40 painted covers, stretch-wrapped",
            partAr = "بالتة ٤٠ غطا مطلي، متغلفة بالاسترتش",
            arrivedEn = "Pallet of 40 covers from the same supplier as LN-2412, stretch-wrapped, no cartons.",
            arrivedAr = "بالتة ٤٠ غطا من نفس مورد LN-2412، متغلفة استرتش، من غير كراتين.",
            standardEn = "Packaging must protect the part in transit. A crushed corner needs a 100% check of the units under it before any release.",
            standardAr = "التغليف لازم يحمي القطعة في النقل. أي ركن متكسر محتاج فحص ١٠٠٪ للقطع اللي تحته قبل أي إفراج.",
            observedEn = "One corner of the pallet is crushed and the stretch film is torn. 6 covers sit under the crushed corner; the top one has a 3 mm bent edge.",
            observedAr = "ركن من البالتة متكسر والاسترتش مقطوع. ٦ قطع تحت الركن المتكسر؛ أعلاها حرفها متبعج ٣ مم.",
            decision = InspectDecision.HOLD,
            defects =
                listOf(
                    right("transport", "Transport damage to the packaging", "تلف نقل في التغليف"),
                    DefectName("paint", "Paint defect from production", "عيب دهان من الإنتاج"),
                    DefectName("quantity", "Wrong quantity", "كمية غلط"),
                    DefectName("label", "Missing label on the pallet", "ليبل البالتة ناقص"),
                ),
            whyEn = "One unit is already bent and only 6 of 40 were looked at. Hold the pallet for a 100% check and a transport claim; do not release it on a sample.",
            whyAr = "قطعة واحدة اتبعجت و٦ بس من ٤٠ اللي اتفحصوا. علّق البالتة لفحص ١٠٠٪ ومطالبة نقل؛ متفرجش عليها بعينة.",
            ncrModel = "The pallet of 40 painted covers arrived with one crushed corner and torn stretch film. Of the 6 covers under the damage, 1 has a 3 mm bent edge. The pallet is on hold for a 100% check and a transport claim; the other 34 covers are not released yet.",
            sourceEn = "Packaging protection · 100% check after transit damage",
            sourceAr = "حماية التغليف · فحص ١٠٠٪ بعد تلف النقل",
            partWords = listOf("pallet", "cover", "covers"),
            lotWord = "40",
            requirementWords = listOf("100%", "packaging", "transit", "requirement", "check"),
        ),
        InspectScenario(
            id = "plastic-flash",
            familyEn = "Plastic parts",
            familyAr = "قطع بلاستيك",
            partEn = "Front frame, ABS, painted, 50-inch TV",
            partAr = "فريم أمامي، ABS، مطلي، تلفزيون ٥٠ بوصة",
            arrivedEn = "Lot PL-778 · 1,500 front frames · AQL 0.65, level II → sample 125, accept 2, reject 3.",
            arrivedAr = "لوط PL-778 · ١٥٠٠ فريم أمامي · AQL 0.65، مستوى II ← عينة ١٢٥، اقبل ٢، ارفض ٣.",
            standardEn = "No flash on the visible surface. Flash on a hidden rib is minor when it is under 0.5 mm and not sharp.",
            standardAr = "مفيش زوائد (flash) على السطح الظاهر. الزوائد على ضلع مخفي minor لو أقل من ٠٫٥ مم ومش حادة.",
            observedEn = "4 frames with flash along the top visible edge: 0.8 mm and sharp to the touch.",
            observedAr = "٤ فريمات فيهم زوائد على الحرف العلوي الظاهر: ٠٫٨ مم وحادة للمس.",
            decision = InspectDecision.REJECT,
            defects =
                listOf(
                    right("flash", "Flash on the visible surface", "زوائد على السطح الظاهر"),
                    DefectName("short", "Short shot", "نقص حقن"),
                    DefectName("sink", "Sink mark", "انخفاض سطحي"),
                    DefectName("warp", "Warping", "التواء"),
                ),
            whyEn = "4 defects against an accept number of 2: the lot fails. The flash is on the visible surface and sharp, so it is not the minor hidden-rib case.",
            whyAr = "٤ عيوب مقابل رقم قبول ٢: اللوط مرفوض. الزوائد على السطح الظاهر وحادة، فمش حالة الضلع المخفي البسيطة.",
            ncrModel = "In lot PL-778 (1,500 front frames, sample 125, AQL 0.65 level II), 4 frames showed 0.8 mm sharp flash along the visible top edge. The standard allows no flash on the visible surface, so the lot is rejected and held for your containment and tool correction.",
            sourceEn = "Cosmetic limit · visible surface",
            sourceAr = "حد المظهر · السطح الظاهر",
            partWords = listOf("frame", "frames"),
            lotWord = "PL-778",
            requirementWords = listOf("flash", "visible", "standard", "requirement", "0.5"),
        ),
        InspectScenario(
            id = "connector-pushback",
            familyEn = "Connectors",
            familyAr = "الموصلات",
            partEn = "Wire-to-board connector housings with crimped terminals",
            partAr = "بيوت موصلات سلك-بورد مع أطراف مجدولة",
            arrivedEn = "Lot CN-4412 · 5,000 connector housings · AQL 0.65, level II → sample 200, accept 3, reject 4.",
            arrivedAr = "لوط CN-4412 · ٥٠٠٠ بيت موصل · AQL 0.65، مستوى II ← عينة ٢٠٠، اقبل ٣، ارفض ٤.",
            standardEn = "Every terminal must be locked: an audible click, and no movement when pushed back with light thumb pressure. A backed-out terminal is a critical defect with zero acceptance.",
            standardAr = "كل طرف لازم يكون مقفول: صوت كليك، ومفيش حركة لما تدفعه لورا بضغط إبهام خفيف. الطرف الراجع عيب critical بقبول صفر.",
            observedEn = "2 housings have one terminal that is not locked and pushes back under light thumb pressure. A pull test on 10 good terminals passes.",
            observedAr = "بيتين فيهم طرف مش مقفول وبيرجع لورا بضغط إبهام خفيف. اختبار شد على ١٠ أطراف سليمة نجح.",
            decision = InspectDecision.REJECT,
            defects =
                listOf(
                    right("pushback", "Terminal not locked (push-back)", "طرف مش مقفول (رجوع لورا)"),
                    DefectName("bent", "Bent pin", "طرف معوج"),
                    DefectName("colour", "Wrong housing colour", "لون البيت غلط"),
                    DefectName("seal", "Missing seal", "سيل ناقص"),
                ),
            whyEn = "A backed-out terminal gives an intermittent contact in the field, so it is critical: zero acceptance, even though 2 is under the accept number of 3.",
            whyAr = "الطرف الراجع بيعمل توصيل متقطع في التشغيل، فهو critical: قبول صفر، رغم إن ٢ أقل من رقم القبول ٣.",
            ncrModel = "In lot CN-4412 (5,000 connector housings, sample 200, AQL 0.65 level II), 2 housings had one terminal not locked, pushing back under light thumb pressure. A backed-out terminal is a critical defect with zero acceptance, so the lot is rejected. Please confirm your crimping and terminal-lock inspection controls.",
            sourceEn = "Terminal lock check · zero acceptance",
            sourceAr = "فحص قفل الطرف · قبول صفر",
            partWords = listOf("connector", "housing", "terminal"),
            lotWord = "CN-4412",
            requirementWords = listOf("locked", "lock", "critical", "requirement", "zero"),
        ),
    )

/** Families in the order they appear, so the list reads like the inspection plan. */
val INSPECT_FAMILIES: List<Pair<String, String>> =
    INSPECT_SCENARIOS.map { it.familyEn to it.familyAr }.distinct()
