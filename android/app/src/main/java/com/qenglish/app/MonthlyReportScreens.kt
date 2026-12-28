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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

private fun slug(text: String) = text.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

/**
 * Report, as a working section: a month of numbers, and the two or three sentences management
 * reads. The table shows counts, never rates, so the ranking is his work; the verdict is computed
 * from the same numbers, and the English goes through the same free correction the rest of the
 * app uses.
 */
@Composable
fun MonthlyReport(m: AppModel, s: AppState, onExit: () -> Unit) {
    var answers by remember { mutableStateOf<Map<String, MonthAnswer>>(emptyMap()) }
    var open by rememberSaveable { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(m.repo.owner) {
        answers = MonthStore.load(m.repo)
        loaded = true
    }

    val month = MONTH_REPORTS.firstOrNull { it.id == open }
    if (month == null) {
        MonthList(s, answers, loaded, onOpen = { open = it }, onExit = onExit)
    } else {
        BackHandler { open = "" }
        MonthSheet(
            m = m,
            s = s,
            month = month,
            saved = answers[month.id],
            onSaved = { answers = answers + (it.id to it) },
            onClose = { open = "" },
            onNext = { open = MonthStore.next(answers)?.id ?: "" },
        )
    }
}

@Composable
private fun MonthList(
    s: AppState,
    answers: Map<String, MonthAnswer>,
    loaded: Boolean,
    onOpen: (String) -> Unit,
    onExit: () -> Unit,
) {
    val written = MonthStore.written(answers)
    val correct = MonthStore.correct(answers)
    val next = MonthStore.next(answers)

    Title(
        tr(s, "Report", "التقرير"),
        tr(
            s,
            "A month of numbers, and the report management reads: the worst rate, the supplier, the material, the defect, the action.",
            "شهر أرقام، والتقرير اللي الإدارة بتقراه: أعلى معدل، المورد، المادة، العيب، والإجراء.",
        ),
    )
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr(s, "Months written", "شهور مكتوبة"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Ltr { Text("$written / ${MONTH_REPORTS.size}", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.qeTag("month-progress")) }
        }
        LinearProgressIndicator(
            progress = { if (MONTH_REPORTS.isEmpty()) 0f else written.toFloat() / MONTH_REPORTS.size },
            modifier = Modifier.fillMaxWidth().height(4.dp),
        )
        if (written > 0)
            Text(
                tr(s, "$correct of $written right on the supplier, the material and the defect.", "$correct من $written صح في المورد والمادة والعيب."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        if (!loaded) Text(tr(s, "Reading your saved months…", "بقرا شهورك المحفوظة…"), style = MaterialTheme.typography.bodySmall)
        if (next != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(tr(s, "NEXT MONTH", "الشهر الجاي"), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = MaterialTheme.colorScheme.primary)
            Ltr { Text(next.monthEn, style = MaterialTheme.typography.titleMedium, modifier = Modifier.qeTag("month-next-title")) }
            Text(tr(s, next.lineEn, next.lineAr), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = { onOpen(next.id) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).qeTag("month-start-next"),
            ) { Text(tr(s, "Write this month", "اكتب الشهر ده")) }
        } else {
            Text(
                tr(s, "Every month is written. Open any of them again and redo it with the numbers in front of you.", "كل الشهور اتكتبت. افتح أي شهر تاني وأعد كتابته والأرقام قدامك."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    MONTH_REPORTS.forEach { mth ->
        val answer = answers[mth.id]
        Card(
            onClick = { onOpen(mth.id) },
            modifier = Modifier.fillMaxWidth().qeTag("month-open-${mth.id}"),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Ltr { Text(tr(s, mth.monthEn, mth.monthAr), fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                    Ltr {
                        Text(
                            "${mth.rows.size} " + tr(s, "suppliers · ", "مورد · ") + "${mth.rows.sumOf { it.inspected }} " + tr(s, "pieces inspected", "قطعة مفحوصة"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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

    Text(
        tr(
            s,
            "The table gives you counts, not rates: working out the rate and ranking by it is the exercise. Your answers stay on the phone, and the English goes to the free AI only when you press Check.",
            "الجدول بيديك أعداد، مش معدلات: حساب المعدل والترتيب بيه هو التمرين. إجاباتك بتفضل على الموبايل، والإنجليزي بيروح للذكاء الاصطناعي المجاني لما تضغط راجع بس.",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = onExit) { Text(tr(s, "Back to Today", "ارجع لشاشة اليوم")) }
}

@Composable
private fun MonthSheet(
    m: AppModel,
    s: AppState,
    month: MonthReport,
    saved: MonthAnswer?,
    onSaved: (MonthAnswer) -> Unit,
    onClose: () -> Unit,
    onNext: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var supplier by rememberSaveable(month.id) { mutableStateOf(saved?.supplier ?: "") }
    var material by rememberSaveable(month.id) { mutableStateOf(saved?.material ?: "") }
    var defect by rememberSaveable(month.id) { mutableStateOf(saved?.defect ?: "") }
    var action by rememberSaveable(month.id) { mutableStateOf(saved?.action ?: "") }
    var summary by rememberSaveable(month.id) { mutableStateOf(saved?.summary ?: "") }
    var verdict by remember(month.id) { mutableStateOf<ReportVerdict?>(null) }
    var actionCheck by remember(month.id) { mutableStateOf<ActionCheck?>(null) }
    var summaryCheck by remember(month.id) { mutableStateOf<SummaryCheck?>(null) }
    var aiFix by remember(month.id) { mutableStateOf<AiFix?>(null) }
    var aiState by remember(month.id) { mutableStateOf("idle") }
    var saveNote by remember { mutableStateOf("") }
    var wasChecked by remember { mutableStateOf(saved?.checked ?: false) }
    var wasRight by remember { mutableStateOf(saved?.right ?: false) }

    fun persist(checked: Boolean?) {
        val keepChecked = checked ?: wasChecked
        val keepRight = if (checked == null) wasRight else (verdict?.right ?: false)
        val answer =
            MonthAnswer(month.id, supplier, material, defect, action, summary, keepChecked, keepRight, System.currentTimeMillis())
        wasChecked = keepChecked
        wasRight = keepRight
        onSaved(answer)
        scope.launch {
            runCatching { m.repo.draft(MonthStore.PATH, MonthStore.encode(MonthStore.load(m.repo) + (month.id to answer))) }
        }
    }

    val facts = ReportCoach.facts(month)
    val materials = month.rows.map { it.material to it.materialAr }.distinct()
    val defects = month.rows.map { it.topDefect to it.topDefectAr }.distinct()

    TextButton(onClick = onClose, modifier = Modifier.qeTag("month-back")) { Text("← " + tr(s, "All months", "كل الشهور")) }
    Ltr { Text(tr(s, month.monthEn, month.monthAr), style = MaterialTheme.typography.titleLarge, modifier = Modifier.qeTag("month-title")) }
    Text(tr(s, month.lineEn, month.lineAr), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    Panel {
        Text(tr(s, "The numbers", "الأرقام"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Ltr {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.qeTag("month-table")) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr(s, "Supplier", "المورد"), fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.4f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(tr(s, "Material", "المادة"), fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.4f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(tr(s, "Inspected", "مفحوص"), fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.8f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(tr(s, "Defects", "عيوب"), fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.7f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                month.rows.forEach { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(r.supplier, fontSize = 11.sp, modifier = Modifier.weight(1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(r.material, fontSize = 11.sp, modifier = Modifier.weight(1.5f), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(r.inspected.toString(), fontSize = 11.sp, modifier = Modifier.weight(0.7f))
                        Text(r.defects.toString(), fontSize = 11.sp, modifier = Modifier.weight(0.6f))
                    }
                }
            }
        }
        Text(
            tr(s, "No rate column on purpose. Work it out from the count and the inspected quantity.", "مفيش عمود معدل بالقصد. احسبه من العدد والكمية المفحوصة."),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Text(tr(s, "1. Worst defect rate", "١. أعلى معدل عيوب"), style = MaterialTheme.typography.titleMedium)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        month.rows.forEach { r ->
            val selected = supplier == r.supplier
            OutlinedButton(
                onClick = { supplier = r.supplier; verdict = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).qeTag("month-supplier-${slug(r.supplier)}"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
            ) {
                Text(
                    (if (selected) "✓ " else "") + tr(s, r.supplier, r.supplierAr),
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    Text(tr(s, "2. Its material", "٢. المادة بتاعته"), style = MaterialTheme.typography.titleMedium)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        materials.forEach { (en, ar) ->
            val selected = material == en
            OutlinedButton(
                onClick = { material = en; verdict = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).qeTag("month-material-${slug(en)}"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
            ) { Text((if (selected) "✓ " else "") + tr(s, en, ar), fontSize = 13.sp, modifier = Modifier.fillMaxWidth()) }
        }
    }

    Text(tr(s, "3. The defect behind it", "٣. العيب اللي وراه"), style = MaterialTheme.typography.titleMedium)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        defects.forEach { (en, ar) ->
            val selected = defect == en
            OutlinedButton(
                onClick = { defect = en; verdict = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).qeTag("month-defect-${slug(en)}"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
            ) { Text((if (selected) "✓ " else "") + tr(s, en, ar), fontSize = 13.sp, modifier = Modifier.fillMaxWidth()) }
        }
    }

    Text(tr(s, "4. The action", "٤. الإجراء"), style = MaterialTheme.typography.titleMedium)
    Ltr {
        OutlinedTextField(
            action,
            { action = it; verdict = null },
            label = { Text(tr(s, "What happens to the lot or the supplier, and by when", "إيه اللي يحصل للوط أو للمورد، وإمتى")) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().qeTag("month-action-field"),
        )
    }

    Text(tr(s, "5. Two or three sentences for the meeting", "٥. جملتين أو تلاتة للاجتماع"), style = MaterialTheme.typography.titleMedium)
    Ltr {
        OutlinedTextField(
            summary,
            { summary = it; verdict = null },
            label = { Text(tr(s, "Say it the way you would say it to management", "قولها زي ما هتقولها للإدارة")) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth().qeTag("month-summary-field"),
        )
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                val judged = ReportCoach.judge(month, supplier, material, defect)
                verdict = judged
                actionCheck = ReportCoach.checkAction(action)
                summaryCheck = ReportCoach.checkSummary(month, summary)
                persist(checked = true)
                aiFix = null
                aiState = "loading"
                val text = summary
                scope.launch {
                    try {
                        val raw =
                            JSONObject(
                                m.repo.post(
                                    "writing/evaluate",
                                    JSONObject()
                                        .put("doc_type", "quality_report")
                                        .put("mode", "teacher")
                                        .put("text", text)
                                        .put(
                                            "context",
                                            JSONObject()
                                                .put("source", "monthly_report")
                                                .put("month", month.id),
                                        ),
                                )
                            )
                        val fix = AiFeedbackReader.read(raw)
                        aiFix = fix
                        aiState = if (fix == null) "failed" else "ok"
                        if (fix != null) MistakeBook.capture(m.repo, raw, text)
                    } catch (e: Exception) {
                        aiFix = null
                        aiState = "failed"
                    }
                }
            },
            enabled = supplier.isNotEmpty() && material.isNotEmpty() && defect.isNotEmpty() && action.isNotBlank() && summary.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("month-check"),
            shape = RoundedCornerShape(14.dp),
        ) { Text(tr(s, "Check the report", "راجع التقرير")) }
        OutlinedButton(
            onClick = {
                persist(checked = null)
                saveNote = tr(s, "Saved on this phone. You can finish it later.", "اتحفظ على الموبايل. تكملها بعدين.")
            },
            enabled = summary.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("month-save"),
            shape = RoundedCornerShape(14.dp),
        ) { Text(tr(s, "Save for later", "احفظها للبعدين")) }
    }
    if (saveNote.isNotEmpty()) Text(saveNote, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)

    verdict?.let { v ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.qeTag("month-verdict")) {
            Panel(accent = v.right) {
                Text(
                    if (v.right) tr(s, "Right on the numbers", "صح في الأرقام") else tr(s, "Not yet", "لسه"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.qeTag("month-verdict-title"),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (v.supplierRight) "✓" else "✗", color = if (v.supplierRight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Ltr { Text(tr(s, v.facts.worst.supplier, v.facts.worst.supplierAr) + " · " + v.facts.worst.rateText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("month-verdict-supplier")) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (v.materialRight) "✓" else "✗", color = if (v.materialRight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Ltr { Text(tr(s, v.facts.worst.material, v.facts.worst.materialAr), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("month-verdict-material")) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (v.defectRight) "✓" else "✗", color = if (v.defectRight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Ltr { Text(tr(s, v.facts.worst.topDefect, v.facts.worst.topDefectAr), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("month-verdict-defect")) }
                }
            }
            Panel {
                Text(tr(s, "Ranked by rate", "مرتب بالمعدل"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("month-ranking"))
                Ltr {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        v.facts.ranked.forEach { r ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    r.supplier + if (r.supplier == v.facts.worst.supplier) "  ←" else "",
                                    fontSize = 12.sp,
                                    fontWeight = if (r.supplier == v.facts.worst.supplier) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                Text(r.rateText + "  (" + r.defects + "/" + r.inspected + ")", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (v.facts.countIsNotWorst)
                    Text(
                        tr(
                            s,
                            "${v.facts.most.supplier} had the most defects (${v.facts.most.defects}) but a rate of ${v.facts.most.rateText}. The rate decides the priority, not the count.",
                            "${v.facts.most.supplier} عنده أكتر عيوب (${v.facts.most.defects}) لكن معدله ${v.facts.most.rateText}. المعدل هو اللي يحدد الأولوية، مش العدد.",
                        ),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.qeTag("month-count-note"),
                    )
            }
            actionCheck?.let { a ->
                Panel {
                    Text(tr(s, "Your action, read as management reads it", "إجراءك، زي ما الإدارة هتقراه"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("month-action-check"))
                    a.found.forEach { Text("✓ $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                    a.missing.forEach { Text("✗ $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                    a.notes.forEach { Text("• $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            summaryCheck?.let { c ->
                Panel {
                    Text(tr(s, "Your two or three sentences", "جملتينك أو تلاتتك"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("month-summary-check"))
                    Text(
                        tr(s, "${c.sentences} sentences · ${c.words} words", "${c.sentences} جملة · ${c.words} كلمة"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    c.notes.forEach { Text("• $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (c.complete) Text(tr(s, "That is a report line management can act on.", "ده سطر تقرير الإدارة تقدر تتصرف عليه."), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            when (aiState) {
                "loading" ->
                    Text(
                        tr(s, "Checking your English with the free AI…", "بصحح إنجليزيتك بالذكاء الاصطناعي المجاني…"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.qeTag("month-ai-loading"),
                    )
                "failed" ->
                    Text(
                        tr(
                            s,
                            "AI correction is unavailable right now. The phone checks above still stand.",
                            "تصحيح الذكاء الاصطناعي مش متاح دلوقتي. فحوصات الموبايل فوق لسه شغالة.",
                        ),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.qeTag("month-ai-failed"),
                    )
                "ok" ->
                    aiFix?.let { fix ->
                        Panel {
                            Text(tr(s, "What to fix in the English", "اللي يتصلح في الإنجليزي"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("month-ai-fix"))
                            fix.issues.forEach { issue ->
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Ltr { Text("${issue.original} → ${issue.corrected}", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                                    if (issue.why.isNotEmpty()) Text(issue.why, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (fix.corrected.isNotEmpty()) {
                                Text(tr(s, "The corrected report line", "سطر التقرير المصحح"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Ltr { Text(fix.corrected, fontSize = 13.sp) }
                            }
                        }
                    }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onNext,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("month-next"),
                    shape = RoundedCornerShape(14.dp),
                ) { Text(tr(s, "Next month", "الشهر اللي بعده")) }
                OutlinedButton(
                    onClick = { verdict = null; actionCheck = null; summaryCheck = null; aiState = "idle"; aiFix = null },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("month-retry"),
                    shape = RoundedCornerShape(14.dp),
                ) { Text(tr(s, "Try again", "جرّب تاني")) }
            }
            Panel {
                Text(tr(s, "One way to say it", "طريقة تقولها"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("month-model"))
                Ltr { Text(ReportCoach.modelSummary(month), fontSize = 13.sp) }
                Text(tr(s, "Built from this month's numbers, not a fixed answer.", "مبني من أرقام الشهر ده، مش إجابة ثابتة."), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
