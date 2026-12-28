package com.qenglish.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.qenglish.app.store.Legacy
import com.qenglish.app.store.Store
import org.json.JSONObject

/**
 * Decide: the sampling decision at the bench.
 *
 * A lot size and an AQL, and he has to produce the plan the plant actually uses (ISO 2859-1,
 * general level II, AQL 0.65): the sample size, the accept and reject numbers, and then the
 * decision on a sample result. The ladder is the standard's own, so the answer is computed from
 * the lot size and can never drift from the table the explanation quotes.
 */
data class SamplingPlan(val minLot: Int, val maxLot: Int, val code: String, val sample: Int, val accept: Int, val reject: Int) {
    val acRe: String get() = "$accept/$reject"
}

/** ISO 2859-1, single sampling, normal inspection, general level II, AQL 0.65. */
val AQL_LADDER: List<SamplingPlan> =
    listOf(
        SamplingPlan(26, 50, "D", 8, 0, 1),
        SamplingPlan(51, 90, "E", 13, 0, 1),
        SamplingPlan(91, 150, "F", 20, 0, 1),
        SamplingPlan(151, 280, "G", 32, 0, 1),
        SamplingPlan(281, 500, "H", 50, 1, 2),
        SamplingPlan(501, 1_200, "J", 80, 1, 2),
        SamplingPlan(1_201, 3_200, "K", 125, 2, 3),
        SamplingPlan(3_201, 10_000, "L", 200, 3, 4),
    )

fun planFor(lot: Int): SamplingPlan? = AQL_LADDER.firstOrNull { lot in it.minLot..it.maxLot }

/** One lot on the bench: what arrived, and what the sample found. */
data class LotDecision(
    val id: String,
    val partEn: String,
    val partAr: String,
    val lot: Int,
    val found: Int,
    val contextEn: String,
    val contextAr: String,
)

data class DecideVerdict(
    val plan: SamplingPlan,
    val lot: Int,
    val sampleRight: Boolean,
    val acReRight: Boolean,
    val decisionRight: Boolean,
    val found: Int,
) {
    val right: Boolean get() = sampleRight && acReRight && decisionRight
    val shouldAccept: Boolean get() = found <= plan.accept
    val explanationEn: String
        get() =
            "A lot of ${"%,d".format(lot)} pieces falls in the ${"%,d".format(plan.minLot)}–${"%,d".format(plan.maxLot)} range: code ${plan.code}, sample ${plan.sample}, accept ${plan.accept}, reject ${plan.reject}. " +
                "You found $found defect${if (found == 1) "" else "s"}, which " +
                (if (shouldAccept) "is at or under the accept number, so the lot is accepted." else "reaches the reject number, so the lot is rejected.")
    val explanationAr: String
        get() =
            "${"%,d".format(lot)} قطعة في مدى ${"%,d".format(plan.minLot)}–${"%,d".format(plan.maxLot)}: حرف ${plan.code}، عينة ${plan.sample}، اقبل ${plan.accept}، ارفض ${plan.reject}. " +
                "لقيت $found عيب، وده " +
                (if (shouldAccept) "في حدود رقم القبول، فاللوط مقبول." else "وصل لرقم الرفض، فاللوط مرفوض.")
}

object DecideCoach {
    fun judge(scenario: LotDecision, sample: Int, acRe: String, accept: Boolean): DecideVerdict? {
        val plan = planFor(scenario.lot) ?: return null
        return DecideVerdict(
            plan = plan,
            lot = scenario.lot,
            sampleRight = sample == plan.sample,
            acReRight = acRe == plan.acRe,
            decisionRight = accept == (scenario.found <= plan.accept),
            found = scenario.found,
        )
    }

    /** The sample sizes worth offering: the right one, and its neighbours on the ladder. */
    fun sampleOptions(plan: SamplingPlan): List<Int> {
        val all = AQL_LADDER.map { it.sample }
        val index = all.indexOf(plan.sample)
        val window = all.subList((index - 1).coerceAtLeast(0), (index + 2).coerceAtMost(all.size))
        val extra = all.firstOrNull { it !in window }
        return (window + listOfNotNull(extra)).distinct().sorted()
    }

    fun acReOptions(plan: SamplingPlan): List<String> =
        listOf("0/1", "1/2", "2/3", "3/4").sortedBy { if (it == plan.acRe) 1 else 0 }.sorted()
}

data class DecideAnswer(
    val id: String,
    val sample: Int,
    val acRe: String,
    val accept: Boolean,
    val checked: Boolean,
    val right: Boolean,
    val at: Long,
)

object DecideStore {
    const val PATH = "decide/v1"
    /** The document's schema this code writes. Version 1 was the pre-envelope 0.30-0.32 shape. */
    const val VERSION = 2

    private val codec = Legacy.codec(PATH, VERSION, ::parseRaw, ::encodeRaw)

    /** The whole document, upgraded from an older one on the way. */
    fun parse(raw: String): Map<String, DecideAnswer> = Legacy.valueOf(Store.decode(codec, raw), emptyMap())

    /** Reads the document through the store layer and writes back an upgraded one. */
    suspend fun load(repo: Repository): Map<String, DecideAnswer> =
        Store.load(codec, { repo.draft(PATH) }, { repo.draft(PATH, it) }) ?: emptyMap()

    fun encode(value: Map<String, DecideAnswer>): String = Store.encode(codec, value)


    private fun parseRaw(raw: String): Map<String, DecideAnswer> =
        runCatching {
            val answers = JSONObject(raw).optJSONObject("answers") ?: return emptyMap()
            val out = LinkedHashMap<String, DecideAnswer>()
            answers.keys().forEach { id ->
                val o = answers.optJSONObject(id) ?: return@forEach
                out[id] =
                    DecideAnswer(
                        id = id,
                        sample = o.optInt("sample", 0),
                        acRe = o.optString("acRe", ""),
                        accept = o.optBoolean("accept", false),
                        checked = o.optBoolean("checked", false),
                        right = o.optBoolean("right", false),
                        at = o.optLong("at", 0L),
                    )
            }
            out
        }.getOrDefault(emptyMap())

    private fun encodeRaw(answers: Map<String, DecideAnswer>): String {
        val list = JSONObject()
        answers.values.forEach { a ->
            list.put(
                a.id,
                JSONObject()
                    .put("sample", a.sample)
                    .put("acRe", a.acRe)
                    .put("accept", a.accept)
                    .put("checked", a.checked)
                    .put("right", a.right)
                    .put("at", a.at),
            )
        }
        return JSONObject().put("version", 1).put("answers", list).toString()
    }

    fun done(answers: Map<String, DecideAnswer>) = answers.values.count { it.checked }
    fun correct(answers: Map<String, DecideAnswer>) = answers.values.count { it.checked && it.right }
    fun next(answers: Map<String, DecideAnswer>, lots: List<LotDecision> = LOT_DECISIONS): LotDecision? =
        lots.firstOrNull { answers[it.id]?.checked != true }
}

val LOT_DECISIONS: List<LotDecision> =
    listOf(
        LotDecision("mbc-1000", "Painted metal back cover, 55-inch", "غطا معدني مطلي، ٥٥ بوصة", 1_000, 2, "Lot LN-2501 from a local supplier, paint scratches in the previous lot.", "لوط LN-2501 من مورد محلي، وفيه خدوش دهان في اللوط اللي قبله."),
        LotDecision("pcba-600", "Mainboard, 43-inch", "بوردة رئيسية، ٤٣ بوصة", 600, 1, "Lot PCB-2210, first delivery after a supplier process change.", "لوط PCB-2210، أول توريد بعد تغيير في عملية المورد."),
        LotDecision("frame-250", "Front frame, 50-inch", "فريم أمامي، ٥٠ بوصة", 250, 1, "Lot PL-810 from the same mould as last month.", "لوط PL-810 من نفس القالب بتاع الشهر اللي فات."),
        LotDecision("pcba-2000", "Mainboard, 55-inch", "بوردة رئيسية، ٥٥ بوصة", 2_000, 2, "Lot PCB-2231, a supplier with a stable record.", "لوط PCB-2231، مورد سجله مستقر."),
        LotDecision("conn-400", "Connector housing", "بيت موصل", 400, 2, "Lot CN-4601, terminals from a new crimping tool.", "لوط CN-4601، أطراف من أداة تجديل جديدة."),
        LotDecision("label-120", "Rating label", "ليبل المواصفات", 120, 0, "Lot LBL-0470, artwork changed this month.", "لوط LBL-0470، التصميم اتغير الشهر ده."),
        LotDecision("cover-5000", "Painted metal back cover, 65-inch", "غطا معدني مطلي، ٦٥ بوصة", 5_000, 3, "Lot LN-2520, a large delivery before the high season.", "لوط LN-2520، توريد كبير قبل الموسم."),
        LotDecision("plastic-75", "Plastic back cover", "غطا بلاستيك", 75, 1, "Lot PL-822, a trial run from a new supplier.", "لوط PL-822، تشغيل تجريبي من مورد جديد."),
    )

@Composable
fun DecideAtBench(m: AppModel, s: AppState, onExit: () -> Unit) {
    var answers by remember { mutableStateOf<Map<String, DecideAnswer>>(emptyMap()) }
    var open by rememberSaveable { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(m.repo.owner) {
        answers = DecideStore.load(m.repo)
        loaded = true
    }
    val lot = LOT_DECISIONS.firstOrNull { it.id == open }
    if (lot == null) {
        Title(
            tr(s, "Decide", "اقرر"),
            tr(
                s,
                "A lot arrives and you have to size the sample before you look at it: ISO 2859-1, general level II, AQL 0.65, the plan your plant uses.",
                "لوط بيوصل ولازم تحدد العينة قبل ما تبص: ISO 2859-1، مستوى II، AQL 0.65، الخطة اللي مصنعك بيستخدمها.",
            ),
        )
        Panel {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(tr(s, "Lots decided", "لوطات اتقررت"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Ltr { Text("${DecideStore.done(answers)} / ${LOT_DECISIONS.size}", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.qeTag("decide-progress")) }
            }
            LinearProgressIndicator(
                progress = { if (LOT_DECISIONS.isEmpty()) 0f else DecideStore.done(answers).toFloat() / LOT_DECISIONS.size },
                modifier = Modifier.fillMaxWidth().height(4.dp),
            )
            if (DecideStore.done(answers) > 0)
                Text(
                    tr(s, "${DecideStore.correct(answers)} right on the sample, the numbers and the decision.", "${DecideStore.correct(answers)} صح في العينة والأرقام والقرار."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            if (!loaded) Text(tr(s, "Reading your saved decisions…", "بقرا قراراتك المحفوظة…"), style = MaterialTheme.typography.bodySmall)
            DecideStore.next(answers)?.let { n ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(tr(s, "NEXT LOT", "اللوط الجاي"), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = MaterialTheme.colorScheme.primary)
                Ltr { Text(n.partEn + " · " + "%,d".format(n.lot) + " pcs", style = MaterialTheme.typography.titleMedium, modifier = Modifier.qeTag("decide-next-title")) }
                Button(onClick = { open = n.id }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).qeTag("decide-start-next")) {
                    Text(tr(s, "Size this lot", "حدد عينة اللوط ده"))
                }
            }
        }
        LOT_DECISIONS.forEach { d ->
            val a = answers[d.id]
            Card(
                onClick = { open = d.id },
                modifier = Modifier.fillMaxWidth().qeTag("decide-open-${d.id}"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Ltr { Text(d.partEn, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                        Ltr { Text("${"%,d".format(d.lot)} pcs · ${d.found} defect${if (d.found == 1) "" else "s"} in the sample", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Text(
                        when {
                            a == null || !a.checked -> tr(s, "Waiting", "مستني")
                            a.right -> tr(s, "Right", "صح")
                            else -> tr(s, "Review", "راجع")
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color =
                            when {
                                a == null || !a.checked -> MaterialTheme.colorScheme.onSurfaceVariant
                                a.right -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.error
                            },
                    )
                }
            }
        }
        Text(
            tr(
                s,
                "The ladder is the standard's: level II, AQL 0.65, single sampling, normal inspection. The app explains the row you missed.",
                "السلم بتاع المواصفة: مستوى II، AQL 0.65، عينة واحدة، تفتيش عادي. التطبيق بيشرحلك الصف اللي غلطت فيه.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onExit) { Text(tr(s, "Back to Today", "ارجع لشاشة اليوم")) }
    } else {
        BackHandler { open = "" }
        DecideLot(m, s, lot, answers[lot.id], onSaved = { answers = answers + (it.id to it) }, onClose = { open = "" }, onNext = { open = DecideStore.next(answers)?.id ?: "" })
    }
}

@Composable
private fun DecideLot(
    m: AppModel,
    s: AppState,
    scenario: LotDecision,
    saved: DecideAnswer?,
    onSaved: (DecideAnswer) -> Unit,
    onClose: () -> Unit,
    onNext: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val plan = planFor(scenario.lot)
    var sample by rememberSaveable(scenario.id) { mutableStateOf(saved?.sample ?: 0) }
    var acRe by rememberSaveable(scenario.id) { mutableStateOf(saved?.acRe ?: "") }
    var accept by rememberSaveable(scenario.id) { mutableStateOf<Boolean?>(if (saved?.checked == true) saved.accept else null) }
    var verdict by remember(scenario.id) { mutableStateOf<DecideVerdict?>(null) }
    var showLadder by remember { mutableStateOf(false) }

    if (plan == null) {
        Text(tr(s, "This lot size is outside the ladder.", "حجم اللوط ده خارج السلم."))
        return
    }

    TextButton(onClick = onClose, modifier = Modifier.qeTag("decide-back")) { Text("← " + tr(s, "All lots", "كل اللوطات")) }
    Ltr { Text(scenario.partEn, style = MaterialTheme.typography.titleLarge, modifier = Modifier.qeTag("decide-part")) }
    Panel {
        Text(tr(s, "What arrived", "إيه اللي وصل"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Ltr { Text("${"%,d".format(scenario.lot)} pieces · AQL 0.65 · general inspection level II · single sampling, normal inspection", fontSize = 14.sp) }
        Text(tr(s, scenario.contextEn, scenario.contextAr), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Panel(accent = true) {
        Text(tr(s, "What the sample found", "العينة لقيت إيه"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Ltr { Text("${scenario.found} defect${if (scenario.found == 1) "" else "s"} in the sample", fontSize = 14.sp, modifier = Modifier.qeTag("decide-found")) }
    }

    Text(tr(s, "1. Sample size", "١. حجم العينة"), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DecideCoach.sampleOptions(plan).forEach { option ->
            val selected = sample == option
            if (selected)
                Button(onClick = { sample = option; verdict = null }, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("decide-sample-$option"), shape = RoundedCornerShape(12.dp)) {
                    Ltr { Text(option.toString(), fontSize = 13.sp) }
                }
            else
                OutlinedButton(onClick = { sample = option; verdict = null }, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("decide-sample-$option"), shape = RoundedCornerShape(12.dp)) {
                    Ltr { Text(option.toString(), fontSize = 13.sp) }
                }
        }
    }

    Text(tr(s, "2. Accept / reject numbers", "٢. أرقام القبول والرفض"), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DecideCoach.acReOptions(plan).forEach { option ->
            val selected = acRe == option
            if (selected)
                Button(onClick = { acRe = option; verdict = null }, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("decide-acre-${option.replace("/", "-")}"), shape = RoundedCornerShape(12.dp)) {
                    Ltr { Text(option, fontSize = 13.sp) }
                }
            else
                OutlinedButton(onClick = { acRe = option; verdict = null }, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("decide-acre-${option.replace("/", "-")}"), shape = RoundedCornerShape(12.dp)) {
                    Ltr { Text(option, fontSize = 13.sp) }
                }
        }
    }

    Text(tr(s, "3. The decision", "٣. القرار"), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(true to tr(s, "Accept", "اقبل"), false to tr(s, "Reject", "ارفض")).forEach { (value, label) ->
            val selected = accept == value
            if (selected)
                Button(onClick = { accept = value; verdict = null }, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("decide-${if (value) "accept" else "reject"}"), shape = RoundedCornerShape(12.dp)) {
                    Text(label, fontSize = 13.sp)
                }
            else
                OutlinedButton(onClick = { accept = value; verdict = null }, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("decide-${if (value) "accept" else "reject"}"), shape = RoundedCornerShape(12.dp)) {
                    Text(label, fontSize = 13.sp)
                }
        }
    }

    Button(
        onClick = {
            val judged = DecideCoach.judge(scenario, sample, acRe, accept == true)
            verdict = judged
            val answer = DecideAnswer(scenario.id, sample, acRe, accept == true, true, judged?.right ?: false, System.currentTimeMillis())
            onSaved(answer)
            scope.launch {
                runCatching { m.repo.draft(DecideStore.PATH, DecideStore.encode(DecideStore.load(m.repo) + (scenario.id to answer))) }
            }
        },
        enabled = sample > 0 && acRe.isNotEmpty() && accept != null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).qeTag("decide-check"),
        shape = RoundedCornerShape(14.dp),
    ) { Text(tr(s, "Check the plan", "راجع الخطة")) }

    verdict?.let { v ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.qeTag("decide-verdict")) {
            Panel(accent = v.right) {
                Text(
                    if (v.right) tr(s, "Right on the plan and the decision", "صح في الخطة والقرار") else tr(s, "Not yet", "لسه"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.qeTag("decide-verdict-title"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (v.sampleRight) "✓" else "✗", color = if (v.sampleRight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Ltr { Text(tr(s, "Sample", "العينة") + ": " + v.plan.sample, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("decide-verdict-sample")) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (v.acReRight) "✓" else "✗", color = if (v.acReRight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Ltr { Text(tr(s, "Accept / reject", "اقبل / ارفض") + ": " + v.plan.acRe, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("decide-verdict-acre")) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (v.decisionRight) "✓" else "✗", color = if (v.decisionRight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Ltr { Text(if (v.shouldAccept) tr(s, "Accept the lot", "اقبل اللوط") else tr(s, "Reject the lot", "ارفض اللوط"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("decide-verdict-decision")) }
                }
                Ltr { Text(tr(s, v.explanationEn, v.explanationAr), fontSize = 13.sp, modifier = Modifier.qeTag("decide-explanation")) }
            }
            TextButton(onClick = { showLadder = !showLadder }, modifier = Modifier.qeTag("decide-ladder-toggle")) {
                Text(if (showLadder) tr(s, "Hide the ladder", "اخفي السلم") else tr(s, "Show the whole ladder", "اعرض السلم كله"))
            }
            if (showLadder) {
                Panel {
                    Text(tr(s, "Level II · AQL 0.65", "مستوى II · AQL 0.65"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Ltr {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AQL_LADDER.forEach { row ->
                                val mine = row.code == v.plan.code
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        "${"%,d".format(row.minLot)}–${"%,d".format(row.maxLot)}  ${row.code}",
                                        fontSize = 12.sp,
                                        fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text("${row.sample} · ${row.acRe}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onNext, modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("decide-next"), shape = RoundedCornerShape(14.dp)) {
                    Text(tr(s, "Next lot", "اللوط اللي بعده"))
                }
                OutlinedButton(
                    onClick = { verdict = null },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("decide-retry"),
                    shape = RoundedCornerShape(14.dp),
                ) { Text(tr(s, "Try again", "جرّب تاني")) }
            }
        }
    }
}
