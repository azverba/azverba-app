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
import java.util.Locale
import kotlinx.coroutines.launch
import com.qenglish.app.store.Legacy
import com.qenglish.app.store.Store
import org.json.JSONObject

/**
 * Supplier: the conversation after a bad month.
 *
 * He gets the supplier's month (lots, pieces, defects, the defect that repeats) and writes what
 * he tells them and what he asks for. The phone checks the ask itself: containment, root cause,
 * corrective action, verification, a deadline, and the rate stated as the numbers say it. The
 * English then goes through the same free correction the rest of the app uses.
 */
data class SupplierMonth(
    val id: String,
    val supplierEn: String,
    val supplierAr: String,
    val periodEn: String,
    val periodAr: String,
    val lots: Int,
    val pieces: Int,
    val defects: Int,
    val defectEn: String,
    val defectAr: String,
    val contextEn: String,
    val contextAr: String,
) {
    val rate: Double get() = if (pieces <= 0) 0.0 else defects * 100.0 / pieces
    val rateText: String get() = String.format(Locale.US, "%.2f%%", rate)
}

data class SupplierCheck(
    val containment: Boolean,
    val rootCause: Boolean,
    val corrective: Boolean,
    val verification: Boolean,
    val deadline: Boolean,
    val rateRight: Boolean,
    val rateFound: String,
    val notes: List<String>,
    val words: Int,
) {
    val concrete: Boolean get() = containment && rootCause && corrective && verification && deadline && rateRight
}

object SupplierCoach {
    private val containmentWords = listOf("contain", "sort", "hold", "quarantine", "segregat", "100%", "stop shipment", "block")
    private val rootCauseWords = listOf("root cause", "5 why", "five why", "why", "cause", "fishbone", "analysis", "investigat")
    private val correctiveWords = listOf("corrective action", "corrective", "action plan", "8d", "capa", "fix", "change the", "modify", "adjust", "rework")
    private val verificationWords = listOf("verify", "verification", "effectiveness", "evidence", "report", "data", "next lots", "re-measure", "remeasure", "audit", "check the next")

    fun check(month: SupplierMonth, text: String): SupplierCheck {
        val lower = " " + text.lowercase().replace("\n", " ") + " "
        val containment = containmentWords.any { lower.contains(it) }
        val rootCause = rootCauseWords.any { lower.contains(it) }
        val corrective = correctiveWords.any { lower.contains(it) }
        val verification = verificationWords.any { lower.contains(it) }
        val deadline =
            listOf("by ", "before", "within", "deadline", "due", "date").any { lower.contains(it) } ||
                Regex("\\d+\\s*(day|days|week|weeks|month|months)").containsMatchIn(lower)
        val percentages = Regex("(\\d+(?:[.,]\\d+)?)\\s*%").findAll(lower).map { it.groupValues[1].replace(',', '.') }.toList()
        val rateRight = percentages.any { p -> kotlin.math.abs((p.toDoubleOrNull() ?: -1.0) - month.rate) < 0.005 }
        val rateFound = percentages.joinToString(", ")
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

        val notes = mutableListOf<String>()
        if (!containment) notes.add("No containment. What happens to the lots they already shipped, and the stock here?")
        if (!rootCause) notes.add("No root cause ask. They will send a fix without saying why it happened.")
        if (!corrective) notes.add("No corrective action. Name what changes in their process, not only the defect.")
        if (!verification) notes.add("No verification. Say what evidence proves it worked, and over how many lots.")
        if (!deadline) notes.add("No deadline. Ask for a date for each answer.")
        if (!rateRight) {
            if (percentages.isEmpty()) notes.add("State the rate: ${month.defects} of ${"%,d".format(month.pieces)} is ${month.rateText}.")
            else notes.add("Your rate does not match the numbers: ${month.defects} of ${"%,d".format(month.pieces)} is ${month.rateText}, not $rateFound%.")
        }
        if (words.size < 40) notes.add("Short for a supplier message. Four asks and a date need a few lines each.")
        if (text.any { it.code in 0x0600..0x06FF }) notes.add("The message is written in English.")
        if (notes.isEmpty()) notes.add("All five asks are there and the rate is right. Read it once as the supplier will read it.")
        return SupplierCheck(containment, rootCause, corrective, verification, deadline, rateRight, rateFound, notes, words.size)
    }

    fun model(month: SupplierMonth): String =
        "Dear ${month.supplierEn},\n\n" +
            "In ${month.periodEn} we inspected ${"%,d".format(month.pieces)} pieces from ${month.lots} lots and found ${month.defects} defects, a rate of ${month.rateText}. " +
            "The ${month.defectEn.lowercase()} repeats across the lots, so the issue is in your process, not in one batch.\n\n" +
            "Please confirm today what you will do with the lots already shipped and the stock at our end, and hold any further shipment until the containment is agreed. " +
            "Send the root cause with the evidence behind it, the corrective action you will apply to the process, and how you will verify it worked over the next two lots. " +
            "Give us a date for each answer and the data that shows the fix held.\n\n" +
            "Best regards,\nAbdelaziz Amr"
}

data class SupplierAnswer(
    val id: String,
    val text: String,
    val checked: Boolean,
    val concrete: Boolean,
    val at: Long,
)

object SupplierStore {
    const val PATH = "supplier/v1"
    /** The document's schema this code writes. Version 1 was the pre-envelope 0.30-0.32 shape. */
    const val VERSION = 2

    private val codec = Legacy.codec(PATH, VERSION, ::parseRaw, ::encodeRaw)

    /** The whole document, upgraded from an older one on the way. */
    fun parse(raw: String): Map<String, SupplierAnswer> = Legacy.valueOf(Store.decode(codec, raw), emptyMap())

    /** Reads the document through the store layer and writes back an upgraded one. */
    suspend fun load(repo: Repository): Map<String, SupplierAnswer> =
        Store.load(codec, { repo.draft(PATH) }, { repo.draft(PATH, it) }) ?: emptyMap()

    fun encode(value: Map<String, SupplierAnswer>): String = Store.encode(codec, value)


    private fun parseRaw(raw: String): Map<String, SupplierAnswer> =
        runCatching {
            val answers = JSONObject(raw).optJSONObject("answers") ?: return emptyMap()
            val out = LinkedHashMap<String, SupplierAnswer>()
            answers.keys().forEach { id ->
                val o = answers.optJSONObject(id) ?: return@forEach
                out[id] = SupplierAnswer(id, o.optString("text", ""), o.optBoolean("checked", false), o.optBoolean("concrete", false), o.optLong("at", 0L))
            }
            out
        }.getOrDefault(emptyMap())

    private fun encodeRaw(answers: Map<String, SupplierAnswer>): String {
        val list = JSONObject()
        answers.values.forEach { a ->
            list.put(a.id, JSONObject().put("text", a.text).put("checked", a.checked).put("concrete", a.concrete).put("at", a.at))
        }
        return JSONObject().put("version", 1).put("answers", list).toString()
    }

    fun written(answers: Map<String, SupplierAnswer>) = answers.values.count { it.checked }
    fun concrete(answers: Map<String, SupplierAnswer>) = answers.values.count { it.checked && it.concrete }
    fun next(answers: Map<String, SupplierAnswer>, months: List<SupplierMonth> = SUPPLIER_MONTHS): SupplierMonth? =
        months.firstOrNull { answers[it.id]?.checked != true }
}

val SUPPLIER_MONTHS: List<SupplierMonth> =
    listOf(
        SupplierMonth("alnour-03", "Al-Nour", "النور", "March", "مارس", 4, 1_200, 30, "Paint scratch", "خدش الدهان", "Four lots of painted metal back covers, all on the same paint line.", "أربع لوطات غطا معدني مطلي، كلها على نفس خط الدهان."),
        SupplierMonth("delta-05", "Delta Plastics", "دلتا للبلاستيك", "May", "مايو", 3, 2_000, 50, "Warping", "التواء", "Three lots of front frames, moulded after a tool service.", "ثلاث لوطات فريم أمامي، مصبوبة بعد صيانة القالب."),
        SupplierMonth("connectco-06", "ConnectCo", "كونكت كو", "June", "يونيو", 2, 1_600, 16, "Terminal push-back", "رجوع الطرف", "Two lots of connector housings, crimped with a new tool.", "لوطين بيوت موصلات، مجدولة بأداة جديدة."),
        SupplierMonth("epg-05", "EPG (in-house)", "EPG (داخلي)", "May", "مايو", 5, 1_600, 56, "Solder bridge", "كوبري لحام", "Five mainboard lots from the in-house line.", "خمس لوطات بوردات من الخط الداخلي."),
    )

@Composable
fun SupplierTalk(m: AppModel, s: AppState, onExit: () -> Unit) {
    var answers by remember { mutableStateOf<Map<String, SupplierAnswer>>(emptyMap()) }
    var open by rememberSaveable { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(m.repo.owner) {
        answers = SupplierStore.load(m.repo)
        loaded = true
    }
    val month = SUPPLIER_MONTHS.firstOrNull { it.id == open }
    if (month == null) {
        Title(
            tr(s, "Supplier", "المورد"),
            tr(
                s,
                "A supplier's bad month, and what you write to them: containment, root cause, corrective action, verification, and a date.",
                "شهر وحش لمورد، وإنت بتكتب له إيه: احتواء، سبب جذري، إجراء تصحيحي، تحقق، وميعاد.",
            ),
        )
        Panel {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(tr(s, "Messages written", "رسايل اتكتبت"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Ltr { Text("${SupplierStore.written(answers)} / ${SUPPLIER_MONTHS.size}", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.qeTag("supplier-progress")) }
            }
            LinearProgressIndicator(
                progress = { if (SUPPLIER_MONTHS.isEmpty()) 0f else SupplierStore.written(answers).toFloat() / SUPPLIER_MONTHS.size },
                modifier = Modifier.fillMaxWidth().height(4.dp),
            )
            if (SupplierStore.written(answers) > 0)
                Text(
                    tr(s, "${SupplierStore.concrete(answers)} with all five asks and the right rate.", "${SupplierStore.concrete(answers)} فيهم الخمس طلبات والمعدل الصح."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            if (!loaded) Text(tr(s, "Reading your saved messages…", "بقرا رسايلك المحفوظة…"), style = MaterialTheme.typography.bodySmall)
            SupplierStore.next(answers)?.let { n ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(tr(s, "NEXT CONVERSATION", "المحادثة الجاية"), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = MaterialTheme.colorScheme.primary)
                Ltr { Text(tr(s, n.supplierEn, n.supplierAr) + " · " + tr(s, n.periodEn, n.periodAr), style = MaterialTheme.typography.titleMedium, modifier = Modifier.qeTag("supplier-next-title")) }
                Button(onClick = { open = n.id }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).qeTag("supplier-start-next")) {
                    Text(tr(s, "Write to them", "اكتب لهم"))
                }
            }
        }
        SUPPLIER_MONTHS.forEach { sm ->
            val a = answers[sm.id]
            Card(
                onClick = { open = sm.id },
                modifier = Modifier.fillMaxWidth().qeTag("supplier-open-${sm.id}"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Ltr { Text(tr(s, sm.supplierEn, sm.supplierAr), fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                        Ltr { Text("${sm.lots} lots · ${"%,d".format(sm.defects)} defects · ${sm.rateText}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Text(
                        when {
                            a == null || !a.checked -> tr(s, "Waiting", "مستني")
                            a.concrete -> tr(s, "Complete", "كامل")
                            else -> tr(s, "Review", "راجع")
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color =
                            when {
                                a == null || !a.checked -> MaterialTheme.colorScheme.onSurfaceVariant
                                a.concrete -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.error
                            },
                    )
                }
            }
        }
        Text(
            tr(
                s,
                "The app checks the ask, not the politeness: what happens to the shipped lots, the root cause, the corrective action, the verification and a date, with the rate stated as the numbers say.",
                "التطبيق بيفحص الطلب نفسه مش الأدب: إيه هيحصل للوطات المشحونة، السبب الجذري، الإجراء التصحيحي، التحقق والميعاد، والمعدل مكتوب زي الأرقام.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onExit) { Text(tr(s, "Back to Today", "ارجع لشاشة اليوم")) }
    } else {
        BackHandler { open = "" }
        SupplierSheet(m, s, month, answers[month.id], onSaved = { answers = answers + (it.id to it) }, onClose = { open = "" }, onNext = { open = SupplierStore.next(answers)?.id ?: "" })
    }
}

@Composable
private fun SupplierSheet(
    m: AppModel,
    s: AppState,
    month: SupplierMonth,
    saved: SupplierAnswer?,
    onSaved: (SupplierAnswer) -> Unit,
    onClose: () -> Unit,
    onNext: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var text by rememberSaveable(month.id) { mutableStateOf(saved?.text ?: "") }
    var check by remember(month.id) { mutableStateOf<SupplierCheck?>(null) }
    var aiFix by remember(month.id) { mutableStateOf<AiFix?>(null) }
    var aiState by remember(month.id) { mutableStateOf("idle") }
    var saveNote by remember { mutableStateOf("") }
    var wasChecked by remember { mutableStateOf(saved?.checked ?: false) }
    var wasConcrete by remember { mutableStateOf(saved?.concrete ?: false) }

    fun persist(checked: Boolean?) {
        val keepChecked = checked ?: wasChecked
        val keepConcrete = if (checked == null) wasConcrete else (check?.concrete ?: false)
        val answer = SupplierAnswer(month.id, text, keepChecked, keepConcrete, System.currentTimeMillis())
        wasChecked = keepChecked
        wasConcrete = keepConcrete
        onSaved(answer)
        scope.launch {
            runCatching { m.repo.draft(SupplierStore.PATH, SupplierStore.encode(SupplierStore.load(m.repo) + (month.id to answer))) }
        }
    }

    TextButton(onClick = onClose, modifier = Modifier.qeTag("supplier-back")) { Text("← " + tr(s, "All suppliers", "كل الموردين")) }
    Ltr { Text(tr(s, month.supplierEn, month.supplierAr) + " · " + tr(s, month.periodEn, month.periodAr), style = MaterialTheme.typography.titleLarge, modifier = Modifier.qeTag("supplier-title")) }

    Panel {
        Text(tr(s, "The month", "الشهر"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Ltr {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${month.lots} lots · ${"%,d".format(month.pieces)} pieces inspected", fontSize = 14.sp)
                Text("${month.defects} defects · ${month.rateText}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("supplier-rate"))
                Text("Repeating defect: ${month.defectEn}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(tr(s, month.contextEn, month.contextAr), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Text(tr(s, "What you write to them", "إنت بتكتب لهم إيه"), style = MaterialTheme.typography.titleMedium)
    Text(
        tr(
            s,
            "Containment, root cause, corrective action, verification, a date for each. State the rate from the numbers above.",
            "احتواء، سبب جذري، إجراء تصحيحي، تحقق، وميعاد لكل واحد. اذكر المعدل من الأرقام فوق.",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Ltr {
        OutlinedTextField(
            text,
            { text = it; check = null },
            label = { Text(tr(s, "Write it as you would send it", "اكتبها زي ما هتبعتاها")) },
            minLines = 8,
            modifier = Modifier.fillMaxWidth().qeTag("supplier-field"),
        )
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                val judged = SupplierCoach.check(month, text)
                check = judged
                persist(checked = true)
                aiFix = null
                aiState = "loading"
                val body = text
                scope.launch {
                    try {
                        val raw =
                            JSONObject(
                                m.repo.post(
                                    "writing/evaluate",
                                    JSONObject()
                                        .put("doc_type", "supplier_email")
                                        .put("mode", "teacher")
                                        .put("text", body)
                                        .put("context", JSONObject().put("source", "supplier_month").put("supplier", month.supplierEn)),
                                )
                            )
                        val fix = AiFeedbackReader.read(raw)
                        aiFix = fix
                        aiState = if (fix == null) "failed" else "ok"
                        if (fix != null) MistakeBook.capture(m.repo, raw, body)
                    } catch (e: Exception) {
                        aiFix = null
                        aiState = "failed"
                    }
                }
            },
            enabled = text.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("supplier-check"),
            shape = RoundedCornerShape(14.dp),
        ) { Text(tr(s, "Check the ask", "راجع الطلب")) }
        OutlinedButton(
            onClick = {
                persist(checked = null)
                saveNote = tr(s, "Saved on this phone. You can finish it later.", "اتحفظ على الموبايل. تكملها بعدين.")
            },
            enabled = text.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("supplier-save"),
            shape = RoundedCornerShape(14.dp),
        ) { Text(tr(s, "Save for later", "احفظها للبعدين")) }
    }
    if (saveNote.isNotEmpty()) Text(saveNote, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)

    check?.let { c ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.qeTag("supplier-verdict")) {
            Panel(accent = c.concrete) {
                Text(
                    if (c.concrete) tr(s, "All five asks, and the rate is right", "الخمس طلبات موجودة، والمعدل صح") else tr(s, "Not complete yet", "لسه مش كامل"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.qeTag("supplier-verdict-title"),
                )
                listOf(
                    c.containment to tr(s, "Containment of what they shipped", "احتواء اللي اتشحن"),
                    c.rootCause to tr(s, "Root cause with evidence", "سبب جذري بالدليل"),
                    c.corrective to tr(s, "Corrective action on the process", "إجراء تصحيحي على العملية"),
                    c.verification to tr(s, "Verification that it worked", "تحقق إنه نفع"),
                    c.deadline to tr(s, "A date for each answer", "ميعاد لكل إجابة"),
                    c.rateRight to tr(s, "The rate stated: ${month.rateText}", "المعدل مكتوب: ${month.rateText}"),
                ).forEach { (ok, label) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (ok) "✓" else "✗", color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                c.notes.forEach { Text("• $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            when (aiState) {
                "loading" -> Text(tr(s, "Checking your English with the free AI…", "بصحح إنجليزيتك بالذكاء الاصطناعي المجاني…"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.qeTag("supplier-ai-loading"))
                "failed" -> Text(tr(s, "AI correction is unavailable right now. The phone checks above still stand.", "تصحيح الذكاء الاصطناعي مش متاح دلوقتي. فحوصات الموبايل فوق لسه شغالة."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.qeTag("supplier-ai-failed"))
                "ok" -> aiFix?.let { fix ->
                    Panel {
                        Text(tr(s, "What to fix in the English", "اللي يتصلح في الإنجليزي"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("supplier-ai-fix"))
                        fix.issues.forEach { issue ->
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Ltr { Text("${issue.original} → ${issue.corrected}", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                                if (issue.why.isNotEmpty()) Text(issue.why, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (fix.corrected.isNotEmpty()) {
                            Text(tr(s, "The corrected message", "الرسالة المصححة"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Ltr { Text(fix.corrected, fontSize = 13.sp) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onNext, modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("supplier-next"), shape = RoundedCornerShape(14.dp)) {
                    Text(tr(s, "Next supplier", "المورد اللي بعده"))
                }
                OutlinedButton(
                    onClick = { check = null; aiState = "idle"; aiFix = null },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("supplier-retry"),
                    shape = RoundedCornerShape(14.dp),
                ) { Text(tr(s, "Try again", "جرّب تاني")) }
            }
            Panel {
                Text(tr(s, "One way to write it", "طريقة تكتبها"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("supplier-model"))
                Ltr { Text(SupplierCoach.model(month), fontSize = 13.sp) }
            }
        }
    }
}
