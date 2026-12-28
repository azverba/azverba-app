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
import org.json.JSONObject

/**
 * Inspect, as a working section: the lots waiting on his bench, one at a time. The list shows
 * where he stands; a lot opens on the four things an inspection needs and ends with a decision,
 * a defect name and the NCR line, checked against the standard and corrected in English.
 */
@Composable
fun Inspect(m: AppModel, s: AppState, onExit: () -> Unit) {
    var answers by remember { mutableStateOf<Map<String, InspectAnswer>>(emptyMap()) }
    var open by rememberSaveable { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(m.repo.owner) {
        answers = InspectStore.load(m.repo)
        loaded = true
    }

    val scenario = INSPECT_SCENARIOS.firstOrNull { it.id == open }
    if (scenario == null) {
        InspectList(
            s = s,
            answers = answers,
            loaded = loaded,
            onOpen = { open = it },
            onExit = onExit,
        )
    } else {
        BackHandler { open = "" }
        InspectLot(
            m = m,
            s = s,
            scenario = scenario,
            saved = answers[scenario.id],
            onSaved = { answers = answers + (it.id to it) },
            onClose = { open = "" },
            onNext = { open = InspectStore.next(answers)?.id ?: "" },
        )
    }
}

@Composable
private fun InspectList(
    s: AppState,
    answers: Map<String, InspectAnswer>,
    loaded: Boolean,
    onOpen: (String) -> Unit,
    onExit: () -> Unit,
) {
    val inspected = InspectStore.inspected(answers)
    val correct = InspectStore.correct(answers)
    val next = InspectStore.next(answers)
    val total = INSPECT_SCENARIOS.size

    Title(
        tr(s, "Inspect", "افحص"),
        tr(
            s,
            "A lot on your bench: what arrived, what the standard says, what you see. Decide, name the defect, write the NCR line.",
            "لوط على ترابيزتك: إيه اللي وصل، المواصفة بتقول إيه، وإنت شايف إيه. قرر، سمّي العيب، واكتب سطر الـNCR.",
        ),
    )
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr(s, "Inspected", "اتفحص"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Ltr { Text("$inspected / $total", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.qeTag("inspect-progress")) }
        }
        LinearProgressIndicator(
            progress = { if (total == 0) 0f else inspected.toFloat() / total },
            modifier = Modifier.fillMaxWidth().height(4.dp),
        )
        if (inspected > 0)
            Text(
                tr(s, "$correct of $inspected right on the decision and the defect.", "$correct من $inspected صح في القرار واسم العيب."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        if (!loaded) Text(tr(s, "Reading your saved answers…", "بقرا إجاباتك المحفوظة…"), style = MaterialTheme.typography.bodySmall)
        if (next != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(tr(s, "NEXT LOT", "اللوط الجاي"), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = MaterialTheme.colorScheme.primary)
            Ltr { Text(next.partEn, style = MaterialTheme.typography.titleMedium, modifier = Modifier.qeTag("inspect-next-title")) }
            Text(tr(s, next.familyEn, next.familyAr), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = { onOpen(next.id) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).qeTag("inspect-start-next"),
            ) { Text(tr(s, "Inspect this lot", "افحص اللوط ده")) }
        } else {
            Text(
                tr(s, "Every lot is decided. Open any one again and check the answer against the standard.", "كل اللوطات اتقررت. افتح أي واحد تاني وراجع القرار على المواصفة."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    INSPECT_FAMILIES.forEach { (familyEn, familyAr) ->
        Text(tr(s, familyEn, familyAr), style = MaterialTheme.typography.titleMedium)
        INSPECT_SCENARIOS.filter { it.familyEn == familyEn }.forEach { sc ->
            val answer = answers[sc.id]
            Card(
                onClick = { onOpen(sc.id) },
                modifier = Modifier.fillMaxWidth().qeTag("inspect-open-${sc.id}"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Ltr { Text(sc.partEn, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                        Text(sc.arrivedEn.substringBefore(" · "), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        when {
                            answer == null || !answer.checked -> tr(s, "Waiting", "مستني")
                            answer.right -> tr(s, "Right", "صح")
                            else -> tr(s, "Review", "راجع")
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color =
                            when {
                                answer == null || !answer.checked -> MaterialTheme.colorScheme.onSurfaceVariant
                                answer.right -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.error
                            },
                    )
                }
            }
        }
    }

    Text(
        tr(
            s,
            "The decisions are checked on the phone against the standard written into each lot. Your NCR line stays on the phone; it goes to the app's free AI only when you press Check, exactly like the interview answers.",
            "القرارات بتتراجع على الموبايل حسب المواصفة المكتوبة في كل لوط. سطر الـNCR بيفضل على الموبايل؛ بيروح للذكاء الاصطناعي المجاني لما تضغط راجع بس، زي إجابات المقابلة.",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = onExit) { Text(tr(s, "Back to Today", "ارجع لشاشة اليوم")) }
}

@Composable
private fun InspectLot(
    m: AppModel,
    s: AppState,
    scenario: InspectScenario,
    saved: InspectAnswer?,
    onSaved: (InspectAnswer) -> Unit,
    onClose: () -> Unit,
    onNext: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var decision by rememberSaveable(scenario.id) { mutableStateOf(saved?.decision ?: "") }
    var defect by rememberSaveable(scenario.id) { mutableStateOf(saved?.defect ?: "") }
    var ncr by rememberSaveable(scenario.id) { mutableStateOf(saved?.ncr ?: "") }
    var verdict by remember(scenario.id) { mutableStateOf<InspectVerdict?>(null) }
    var check by remember(scenario.id) { mutableStateOf<NcrCheck?>(null) }
    var aiFix by remember(scenario.id) { mutableStateOf<AiFix?>(null) }
    var aiState by remember(scenario.id) { mutableStateOf("idle") }
    var saveNote by remember { mutableStateOf("") }

    var wasChecked by remember { mutableStateOf(saved?.checked ?: false) }
    var wasRight by remember { mutableStateOf(saved?.right ?: false) }

    /** checked = null keeps an earlier check: saving a draft must never erase a verdict. */
    fun persist(checked: Boolean?, right: Boolean) {
        val keepChecked = checked ?: wasChecked
        val keepRight = if (checked == null) wasRight else right
        val answer =
            InspectAnswer(
                id = scenario.id,
                decision = decision,
                defect = defect,
                ncr = ncr,
                checked = keepChecked,
                right = keepRight,
                at = System.currentTimeMillis(),
            )
        wasChecked = keepChecked
        wasRight = keepRight
        onSaved(answer)
        scope.launch {
            runCatching { m.repo.draft(InspectStore.PATH, InspectStore.encode(InspectStore.load(m.repo) + (scenario.id to answer))) }
        }
    }

    TextButton(onClick = onClose, modifier = Modifier.qeTag("inspect-back")) {
        Text("← " + tr(s, "All lots", "كل اللوطات"))
    }
    Text(tr(s, scenario.familyEn, scenario.familyAr), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = MaterialTheme.colorScheme.primary)
    Ltr { Text(scenario.partEn, style = MaterialTheme.typography.titleLarge, modifier = Modifier.qeTag("inspect-part")) }

    Panel {
        Text(tr(s, "What arrived", "إيه اللي وصل"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Ltr { Text(tr(s, scenario.arrivedEn, scenario.arrivedAr), fontSize = 14.sp) }
    }
    Panel {
        Text(tr(s, "What the standard says", "المواصفة بتقول إيه"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Ltr { Text(tr(s, scenario.standardEn, scenario.standardAr), fontSize = 14.sp) }
        Text(tr(s, scenario.sourceEn, scenario.sourceAr), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Panel(accent = true) {
        Text(tr(s, "What you see", "إنت شايف إيه"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Ltr { Text(tr(s, scenario.observedEn, scenario.observedAr), fontSize = 14.sp, modifier = Modifier.qeTag("inspect-observed")) }
    }

    Text(tr(s, "Your decision", "قرارك"), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InspectDecision.values().forEach { d ->
            val selected = decision == d.key
            val label = tr(s, d.en, d.ar)
            if (selected)
                Button(
                    onClick = { decision = d.key; verdict = null },
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("inspect-decision-${d.key}"),
                    shape = RoundedCornerShape(12.dp),
                ) { Text(label, fontSize = 13.sp) }
            else
                OutlinedButton(
                    onClick = { decision = d.key; verdict = null },
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("inspect-decision-${d.key}"),
                    shape = RoundedCornerShape(12.dp),
                ) { Text(label, fontSize = 13.sp) }
        }
    }

    Text(tr(s, "Name the defect", "سمّي العيب"), style = MaterialTheme.typography.titleMedium)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        scenario.defects.forEach { d ->
            val selected = defect == d.key
            OutlinedButton(
                onClick = { defect = d.key; verdict = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).qeTag("inspect-defect-${d.key}"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                ),
            ) {
                Text(
                    (if (selected) "✓ " else "") + tr(s, d.en, d.ar),
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    Text(tr(s, "The NCR line, in English", "سطر الـNCR بالإنجليزي"), style = MaterialTheme.typography.titleMedium)
    Text(
        tr(s, "Part and lot, sample and defect count, the requirement, and the disposition. One short paragraph.", "القطعة واللوط، العينة وعدد العيوب، المواصفة، والقرار. فقرة قصيرة."),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Ltr {
        OutlinedTextField(
            ncr,
            { ncr = it; verdict = null },
            label = { Text(tr(s, "Write it as you would send it to the supplier", "اكتبها زي ما هتبعتاها للمورد")) },
            minLines = 4,
            modifier = Modifier.fillMaxWidth().qeTag("inspect-ncr-field"),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                val judged = InspectCoach.judge(scenario, InspectDecision.of(decision), defect)
                verdict = judged
                check = InspectCoach.checkNcr(scenario, ncr)
                persist(checked = true, right = judged.right)
                aiFix = null
                aiState = "loading"
                val line = ncr
                scope.launch {
                    try {
                        val raw =
                            JSONObject(
                                m.repo.post(
                                    "writing/evaluate",
                                    JSONObject()
                                        .put("doc_type", "ncr")
                                        .put("mode", "teacher")
                                        .put("text", line)
                                        .put(
                                            "context",
                                            JSONObject()
                                                .put("source", "inspection_scenario")
                                                .put("scenario", scenario.id)
                                                .put("part", scenario.partEn),
                                        ),
                                )
                            )
                        val fix = AiFeedbackReader.read(raw)
                        aiFix = fix
                        aiState = if (fix == null) "failed" else "ok"
                        if (fix != null) MistakeBook.capture(m.repo, raw, line)
                    } catch (e: Exception) {
                        aiFix = null
                        aiState = "failed"
                    }
                }
            },
            enabled = decision.isNotEmpty() && defect.isNotEmpty() && ncr.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("inspect-check"),
            shape = RoundedCornerShape(14.dp),
        ) { Text(tr(s, "Check my decision", "راجع قراري")) }
        OutlinedButton(
            onClick = {
                persist(checked = null, right = false)
                saveNote = tr(s, "Saved on this phone. You can finish it later.", "اتحفظ على الموبايل. تكملها بعدين.")
            },
            enabled = ncr.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("inspect-save"),
            shape = RoundedCornerShape(14.dp),
        ) { Text(tr(s, "Save for later", "احفظها للبعدين")) }
    }
    if (saveNote.isNotEmpty()) Text(saveNote, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)

    verdict?.let { v ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.qeTag("inspect-verdict")) {
            Panel(accent = v.right) {
                Text(
                    if (v.right) tr(s, "Right on both", "صح في الاتنين") else tr(s, "Not yet", "لسه"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.qeTag("inspect-verdict-title"),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (v.decisionRight) "✓" else "✗", color = if (v.decisionRight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Ltr {
                        Text(
                            tr(s, "Decision", "القرار") + ": " + tr(s, v.correctDecision.en, v.correctDecision.ar),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.qeTag("inspect-verdict-decision"),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (v.defectRight) "✓" else "✗", color = if (v.defectRight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Ltr {
                        Text(
                            tr(s, v.correctDefect.en, v.correctDefect.ar),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.qeTag("inspect-verdict-defect"),
                        )
                    }
                }
                Ltr { Text(tr(s, v.whyEn, v.whyAr), fontSize = 13.sp) }
            }
            check?.let { c ->
                Panel {
                    Text(tr(s, "Your NCR line, read as the supplier will read it", "سطر الـNCR، زي ما المورد هيقراه"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("inspect-ncr-check"))
                    Text(tr(s, "${c.words} words", "${c.words} كلمة"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    c.found.forEach { Text("✓ $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                    c.missing.forEach { Text("✗ $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                    c.notes.forEach { Text("• $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            when (aiState) {
                "loading" ->
                    Text(
                        tr(s, "Checking your English with the free AI…", "بصحح إنجليزيتك بالذكاء الاصطناعي المجاني…"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.qeTag("inspect-ai-loading"),
                    )
                "failed" ->
                    Text(
                        tr(
                            s,
                            "AI correction is unavailable right now. The phone check above still stands.",
                            "تصحيح الذكاء الاصطناعي مش متاح دلوقتي. فحص الموبايل فوق لسه شغال.",
                        ),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.qeTag("inspect-ai-failed"),
                    )
                "ok" ->
                    aiFix?.let { fix ->
                        Panel {
                            Text(tr(s, "What to fix in the English", "اللي يتصلح في الإنجليزي"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("inspect-ai-fix"))
                            fix.issues.forEach { issue ->
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Ltr { Text("${issue.original} → ${issue.corrected}", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                                    if (issue.why.isNotEmpty()) Text(issue.why, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (fix.corrected.isNotEmpty()) {
                                Text(tr(s, "The corrected line", "السطر المصحح"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Ltr { Text(fix.corrected, fontSize = 13.sp) }
                            }
                        }
                    }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onNext,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("inspect-next"),
                    shape = RoundedCornerShape(14.dp),
                ) { Text(tr(s, "Next lot", "اللوط اللي بعده")) }
                OutlinedButton(
                    onClick = { verdict = null; check = null; aiState = "idle"; aiFix = null },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("inspect-retry"),
                    shape = RoundedCornerShape(14.dp),
                ) { Text(tr(s, "Try again", "جرّب تاني")) }
            }
            Panel {
                Text(tr(s, "One way to say it", "طريقة تقولها"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Ltr { Text(scenario.ncrModel, fontSize = 13.sp) }
                Text(
                    tr(s, "A model line for this lot, not the only right wording.", "سطر نموذجي للوط ده، مش الصيغة الوحيدة الصح."),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
