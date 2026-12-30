package com.qenglish.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun LearningInsights(m: AppModel, s: AppState, go: (String, String) -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var recommendations by remember { mutableStateOf<JSONObject?>(null) }
    var offline by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        m.read {
            try {
                // The saved copy is on screen before the network is asked, so the screen answers at
                // once instead of showing a spinner for as long as the request takes.
                val a = m.repo.cacheGetWaking(
                    "analytics",
                    { m.note(it) },
                    { fresh -> data = runCatching { JSONObject(fresh) }.getOrNull() },
                )
                if (data == null) data = runCatching { JSONObject(a.first) }.getOrNull()
                offline = a.second
                recommendations = runCatching {
                    JSONObject(
                        m.repo.cacheGetWaking(
                            "recommendations",
                            { m.note(it) },
                            { fresh -> recommendations = runCatching { JSONObject(fresh) }.getOrNull() },
                        ).first
                    )
                }.getOrNull()
            } finally { loading = false }
        }
    }
    if (loading) LoadingPanel(s)
    data?.let { d ->
        InsightsSummary(d, s, offline)
        TextButton(onClick = { go("vocab", "") }) {
            Text(tr(s, "Review vocabulary", "راجع المصطلحات"))
        }
    }
    recommendations?.let { r ->
        Panel {
            Text(tr(s, "Recommended next lessons", "دروس مقترحة ليك"), fontWeight = FontWeight.Bold)
            if (!r.optBoolean("has_assessment"))
                Text(
                    tr(
                        s,
                        "Starter suggestions. Complete an assessment for more specific recommendations.",
                        "اقتراحات مبدئية. كمل التقييم لتخصيص أدق.",
                    )
                )
            Text(
                tr(
                    s,
                    "Suggested difficulty only; assessed CEFR is unchanged.",
                    "الصعوبة مقترحة فقط؛ مستواك المقيّم لا يتغير.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            r.a("lessons").objects().forEachIndexed { index, l ->
                Ltr {
                    Column {
                        Text(l.s("title"), fontWeight = FontWeight.Bold)
                        Text(displayReason(l.s("reason")))
                    }
                }
                if (index == 0)
                    Action(tr(s, "Start here", "ابدأ هنا"), !s.busy) { go("lesson", l.s("id")) }
                else
                    TextButton(onClick = { go("lesson", l.s("id")) }, enabled = !s.busy) {
                        Text(tr(s, "Open lesson", "افتح الدرس"))
                    }
            }
            if (r.a("lessons").length() == 0)
                Text(tr(s, "No incomplete lessons right now.", "مفيش دروس لسه مفتوحة دلوقتي."))
        }
    }
}

@Composable
fun InsightsSummary(d: JSONObject, s: AppState, offline: Boolean = false) {
    var details by rememberSaveable { mutableStateOf(false) }
    Panel {
        Text(tr(s, "Your saved learning progress", "تقدمك المحفوظ"), fontWeight = FontWeight.Bold)
        if (offline)
            Text(
                tr(
                    s,
                    "Saved copy. Refresh online for current progress.",
                    "نسخة محفوظة. اتصل بالنت لتحديث التقدم.",
                )
            )
        Text(
            "\u2066${d.optInt("completed_lessons")} / ${d.optInt("available_lessons")}\u2069 " +
                tr(s, "units completed, lessons and reviews", "وحدات مكتملة، دروس ومراجعات")
        )
        LinearProgressIndicator(
            progress = { (d.optInt("curriculum_completion_percent") / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            EvidenceMetric(d.optInt("streak").toString(),tr(s,"day streak","أيام متتالية"),Modifier.weight(1f))
            EvidenceMetric(d.optInt("weekly_actions").toString(),tr(s,"saved actions / 7 days","نشاط محفوظ / ٧ أيام"),Modifier.weight(1f))
            EvidenceMetric(d.optInt("monthly_actions").toString(),tr(s,"saved actions / 30 days","نشاط محفوظ / ٣٠ يوم"),Modifier.weight(1f))
        }
        Text(
            tr(s, "Recorded engaged hours", "ساعات التدريب المسجلة") +
                ": " +
                if (d.isNull("recorded_hours")) tr(s, "not recorded", "غير متاحة")
                else d.s("recorded_hours")
        )
        Text(
            tr(s, "Vocabulary due / difficult", "مصطلحات مستحقة / صعبة") +
                ": \u2066${d.o("cards").optInt("due")} / ${d.o("cards").optInt("difficult")}\u2069"
        )
        Text(
            tr(s, "Recall", "الاسترجاع") +
                ": " +
                if (d.isNull("recall_percent")) "—" else "${d.optInt("recall_percent")}%"
        )
        Text(
            tr(s, "Plan activities complete", "أنشطة الخطة المكتملة") +
                ": \u2066${d.o("plan").optInt("done")}/${d.o("plan").optInt("total")}\u2069"
        )
        Text(
            tr(
                s,
                "Daily goal: one meaningful saved learning action",
                "الهدف اليومي: نشاط تعلّم حقيقي محفوظ",
            ) + if (d.o("daily_goal").optBoolean("completed")) " ✓" else " ○"
        )
        Text(
            tr(s, "Weekly challenge: 3 active days", "التحدي الأسبوعي: ٣ أيام نشطة") +
                ": \u2066${d.o("weekly_challenge").optInt("active_days")}/3\u2069"
        )
        if (d.a("badges").length() > 0) {
            Text(tr(s, "Earned milestones", "إنجازاتك"), fontWeight = FontWeight.Bold)
            d.a("badges").strings().forEach { Ltr { Text("✓ $it") } }
        }
        TextButton(onClick = { details = !details }) {
            Text(tr(s, "Skills and history", "المهارات والسجل"))
        }
        if (details) {
            ProgressEvidence(d, s)
            Text(tr(s, "Weakest assessed areas", "أضعف المجالات في التقييم"))
            d.a("weakest").objects().forEach {
                Text("${it.s("skill").human()} · ${it.s("score")}/100")
            }
            Text(tr(s, "Strongest assessed areas", "أقوى المجالات في التقييم"))
            d.a("strongest").objects().forEach {
                Text("${it.s("skill").human()} · ${it.s("score")}/100")
            }
            d.a("skill_history").objects().forEach {
                Text(
                    "${it.s("created_at").take(10)} · ${it.s("skill").human()} · ${it.s("cefr")} · ${it.s("score")}"
                )
            }
            d.a("assessments").objects().forEach {
                Text("${it.s("started_at").take(10)} · ${it.s("kind")} · ${it.s("status")}")
            }
            d.a("activity")
                .objects()
                .filter { it.optInt("actions") > 0 }
                .forEach { Text("${it.s("date")}: ${it.optInt("actions")}") }
            Text(
                tr(
                    s,
                    "Dates use your profile timezone. Hours are never inferred from lesson duration.",
                    "الأيام حسب توقيت الحساب. لا نستنتج الساعات من مدة الدرس.",
                )
            )
        }
    }
}

@Composable
private fun EvidenceMetric(value:String,label:String,modifier:Modifier=Modifier){
    Column(modifier.padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text(value,style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.primary)
        Text(label,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun VocabularyLibrary(m: AppModel, s: AppState) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf("") }
    var collection by rememberSaveable { mutableStateOf("") }
    var difficult by rememberSaveable { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    suspend fun fetchLibrary() {
        val path = "vocab/library?q=${java.net.URLEncoder.encode(query,"UTF-8")}&collection=${java.net.URLEncoder.encode(collection,"UTF-8")}&difficult=$difficult&level=$level"
        val r = m.repo.cacheGet(path)
        data = JSONObject(r.first)
        offline = r.second
    }
    fun load() { m.launch { fetchLibrary() } }
    LaunchedEffect(Unit) { m.read { fetchLibrary() } }
    var removeTerm by remember { mutableStateOf<JSONObject?>(null) }
    ReportPractice(s,m.repo.owner,onCustomSave={fields,done->
        m.launch {
            try {
                val r=JSONObject(m.repo.post("vocab/personal/custom",fields))
                done(true,if(r.optBoolean("saved")) tr(s,"Private phrase saved for review. Meaning is user-authored, not an automatic translation.","اتحفظت العبارة الخاصة للمراجعة. المعنى من كتابتك، مش ترجمة آلية.") else tr(s,"This phrase already exists. Review schedules unchanged.","العبارة موجودة بالفعل. مواعيد المراجعة لم تتغير."))
                try { fetchLibrary() } catch(e:Exception) {
                    if(e is kotlinx.coroutines.CancellationException) throw e
                    m.note(tr(s,"Phrase saved. Library refresh failed; use Refresh to reload.","العبارة اتحفظت. تحديث المكتبة لم ينجح؛ استخدم تحديث لإعادة التحميل."))
                }
            } catch(e:Exception) {
                if(e is kotlinx.coroutines.CancellationException) throw e
                done(false,tr(s,"Not saved. ","لم يتم الحفظ. ")+(e.message?:"Retry."))
            }
        }
    }) { ids,done ->
        m.launch {
            val r=JSONObject(m.repo.post("vocab/personal/patterns",obj("ids" to JSONArray(ids))))
            done(tr(s,"Saved ${r.optInt("saved")} new; ${r.optInt("already_saved")} already existed. Existing schedules unchanged.","تم حفظ ${r.optInt("saved")} جديد؛ ${r.optInt("already_saved")} موجود بالفعل. مواعيد المراجعة القديمة لم تتغير."))
            data=JSONObject(m.repo.get("vocab/library?q=${java.net.URLEncoder.encode(query,"UTF-8")}&collection=${java.net.URLEncoder.encode(collection,"UTF-8")}&difficult=$difficult&level=$level"))
        }
    }
    removeTerm?.let { t -> AlertDialog(onDismissRequest={if(!s.busy)removeTerm=null},title={Text(tr(s,"Remove personal item?","حذف العنصر الشخصي؟"))},text={Text(tr(s,"This removes the item and its review history from your account.","ده بيحذف العنصر ومراجعاته من حسابك."))},confirmButton={TextButton(enabled=!s.busy,onClick={m.launch {m.repo.delete("vocab/personal/${t.s("id")}");removeTerm=null;data=JSONObject(m.repo.get("vocab/library"))}}){Text(tr(s,"Delete","حذف"))}},dismissButton={TextButton(onClick={removeTerm=null},enabled=!s.busy){Text(tr(s,"Cancel","إلغاء"))}}) }
    Panel {
        Text(tr(s, "Term library", "مكتبة المصطلحات"), fontWeight = FontWeight.Bold)
        if (offline)
            Text(
                tr(
                    s,
                    "You are offline. Enrolling needs a connection.",
                    "نسخة محفوظة. إضافة الكروت محتاجة نت.",
                )
            )
        OutlinedTextField(
            query,
            { query = it.take(100) },
            label = { Text(tr(s, "Search English or Arabic", "بحث بالإنجليزي أو العربي")) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(onClick = { load() }, enabled = !s.busy) { Text(tr(s, "Search", "بحث")) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(
                difficult,
                {
                    difficult = it
                    load()
                },
            )
            Text(tr(s, "Difficult words only", "الكلمات الصعبة فقط"))
        }
        TextButton(
            onClick = {
                collection = ""
                load()
            }
        ) {
            Text(tr(s, "All collections", "كل المجموعات"))
        }
        Text(tr(s,"Study level, where classified","مستوى دراسة حيث يوجد تصنيف"))
        Row { listOf("", "A2", "B2", "C1").forEach { value -> TextButton(onClick={level=value;load()}) { Text(value.ifEmpty { "All" }) } } }
        data?.a("collections")?.objects()?.forEach { c ->
            Row {
                TextButton(
                    onClick = {
                        collection = c.s("collection")
                        load()
                    },
                    enabled = !s.busy,
                ) {
                    Text(c.s("collection"))
                }
                TextButton(
                    onClick = {
                        m.launch {
                            m.repo.post("vocab/collections/${c.s("collection")}/enroll")
                            load()
                        }
                    },
                    enabled = !s.busy,
                ) {
                    Text("+ ${c.optInt("count")}")
                }
            }
        }
        if (data?.a("terms")?.length() == 0) Text(tr(s, "No matching terms.", "مفيش نتائج مطابقة."))
    }
    data?.a("terms")?.objects()?.forEach { t ->
        var expanded by remember(t.s("id")) { mutableStateOf(false) }
        Panel {
            TextButton(onClick = { expanded = !expanded }) {
                Text(t.s("term") + " · " + t.s("arabic"))
            }
            if (expanded) {
                if(t.optBoolean("personal_report_item")) TextButton(onClick={removeTerm=t},enabled=!s.busy){Text(tr(s,"Remove personal item","حذف العنصر الشخصي"))}
                Text(t.s("definition"))
                Text(t.s("example"))
                Ltr { Column {
                    Text(t.s("professional_use"))
                    Text(t.s("cefr").ifEmpty { "Unclassified" }+": "+t.s("level_basis"))
                    Text("Collocations: "+t.a("collocations").strings().joinToString(" · "))
                    if(t.a("synonyms").length()>0) Text("Related meanings: "+t.a("synonyms").strings().joinToString(" · "))
                    Text(t.s("review_recommendation"))
                } }
                Text(
                    "${t.optInt("lapses")} lapses · ${t.optInt("repetitions")} repetitions · ${t.optInt("interval_days")} days"
                )
                if (t.optBoolean("difficult"))
                    Text(
                        tr(
                            s,
                            "Difficult: prioritise this word.",
                            "كلمة صعبة: ركز عليها في المراجعة.",
                        )
                    )
            }
        }
    }
}

@Composable
fun WritingTools(m: AppModel, s: AppState, text: String, doc: String, onUse: (String, String) -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var saved by remember { mutableStateOf(setOf<String>()) }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    var offline by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        m.read {
            val r = m.repo.cacheGet("writing/tools/library")
            data = JSONObject(r.first)
            offline = r.second
            saved =
                runCatching { JSONArray(m.repo.draft("template-favourites")).strings().toSet() }
                    .getOrDefault(emptySet())
        }
    }
    if(data!=null) CloudCopy(m,s,"template-favourites",obj("ids" to JSONArray(saved.toList()))) { copy ->
        saved=copy.a("ids").strings().toSet()
        m.repo.draft("template-favourites",JSONArray(saved.toList()).toString())
    }
    data?.let { d ->
        Panel {
            Text(
                tr(s, "Templates and writing practice", "قوالب وتدريب الكتابة"),
                fontWeight = FontWeight.Bold,
            )
            Text(
                tr(
                    s,
                    "Static tools, no AI quota. Favourites stay local unless you choose to save a cloud copy.",
                    "أدوات ثابتة بدون استهلاك AI. المفضلة محلية إلا لو اخترت حفظ نسخة سحابية.",
                )
            )
            if (offline)
                Text(
                    tr(
                        s,
                        "Cached tools. No AI connection required.",
                        "أدوات محفوظة. مش محتاجة اتصال بالذكاء الاصطناعي.",
                    )
                )
            (d.a("templates").objects()+d.a("professional_library").objects())
                .sortedByDescending { it.s("id") in saved }
                .forEach { t ->
                    var expanded by remember(t.s("id")) { mutableStateOf(false) }
                    TextButton(onClick = { expanded = !expanded }) {
                        Text((if (t.s("id") in saved) "★ " else "") + t.s("title"))
                    }
                    if (expanded) {
                        Ltr { Text(t.s("task")) }
                        TemplateGuidance(t)
                        Ltr { Text(t.s("text")) }
                        OutlinedButton(
                            onClick = {
                                if (text.isBlank()) onUse(t.s("doc_type"), t.s("text"))
                                else pending = t
                            }
                        ) {
                            Text(tr(s, "Use template", "استخدم القالب"))
                        }
                        TextButton(
                            onClick = {
                                m.launch {
                                    saved =
                                        if (t.s("id") in saved) saved - t.s("id")
                                        else saved + t.s("id")
                                    m.repo.draft(
                                        "template-favourites",
                                        JSONArray(saved.toList()).toString(),
                                    )
                                }
                            }
                        ) {
                            Text(if (t.s("id") in saved) "★ Saved" else "☆ Save")
                        }
                    }
                }
            Text(tr(s, "Common mistakes", "أخطاء شائعة"), fontWeight = FontWeight.Bold)
            d.a("examples").objects().forEach { e ->
                Ltr { Text(e.s("before") + " → " + e.s("after")) }
                Text(if (s.arabic) e.s("why_ar") else e.s("why"))
            }
            Text(
                tr(s, "Local preflight, not a grammar score", "مراجعة محلية، مش تقييم قواعد"),
                fontWeight = FontWeight.Bold,
            )
            d.a("checklist").strings().forEach { Text("• $it") }
            val issues = writingChecks(text,doc)
            issues.forEach { Ltr { Text("• $it") } }
            Text("Local hints only, not complete grammar correction or fact verification.")
        }
    }
    pending?.let { t ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(tr(s, "Replace current draft?", "استبدال النص الحالي؟")) },
            text = {
                Text(
                    tr(
                        s,
                        "Use the template instead of the text currently in the editor.",
                        "استخدام القالب بدل النص الموجود في المحرر.",
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUse(t.s("doc_type"), t.s("text"))
                        pending = null
                    }
                ) {
                    Text(tr(s, "Replace", "استبدال"))
                }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(tr(s, "Cancel", "إلغاء")) }
            },
        )
    }
}

/**
 * The study-band chips.
 *
 * `picked` is what makes "nothing chosen yet" expressible. The empty id is a real choice here -
 * it is the "All lessons" chip - so `path == id` alone reported a selection the learner had not
 * made, and the empty initial path drew "All lessons" as selected before anyone touched the row.
 * The caller knows whether a path has been chosen; this is the component that decides what
 * "selected" means, so it has to be told.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PathSelector(path: String, s: AppState, picked: Boolean = true, onSelect: (String)->Unit) {
    var details by remember { mutableStateOf(false) }
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(tr(s,"Learning paths","مسارات التعلّم"),fontWeight=FontWeight.Bold)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("beginner" to "Beginner A1/A2", "intermediate" to "Intermediate B1/B2", "advanced" to "Advanced C1/C2", "presentations" to "Presentations / العروض", "" to "All lessons / كل الدروس").forEach { (id,title) ->
                FilterChip(selected=picked&&path==id,onClick={onSelect(id)},label={Ltr { Text(title) }})
            }
        }
        TextButton(onClick={details=!details}){Text(tr(s,"About study bands","عن مسارات الدراسة"))}
        if(details)Text(tr(s,"Study bands, not assessed levels. Core units: A2, B2, C1. Not exhaustive A1-C2 coverage.","نطاقات للدراسة وليست نتائج تقييم. الوحدات الأساسية: A2 وB2 وC1. ليست تغطية كاملة لكل المستويات."),style=MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun ScenarioStudy(sc: JSONObject, s: AppState) {
    Ltr { Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(sc.s("description"),fontWeight=FontWeight.Bold)
        sc.a("learning_objectives").strings().forEach { Text("• $it") }
        Text(sc.s("instructions"))
        Text(sc.a("vocabulary").strings().joinToString(" · "))
        sc.a("expected_expressions").strings().forEach { Text(it) }
        Text("Model dialogue",fontWeight=FontWeight.Bold)
        sc.a("model_dialogue").objects().forEach { Text(it.s("speaker")+": "+it.s("text")) }
        Text("Suggested responses",fontWeight=FontWeight.Bold)
        sc.a("suggested_responses").strings().forEach { Text(it) }
        sc.a("common_mistakes").objects().forEach { Text(it.s("before")+" → "+it.s("explanation")) }
        sc.a("grammar_explanations").objects().forEach { Text(it.s("en")); if(s.arabic) Text(it.s("ar")) }
        Text("Final task, no AI required",fontWeight=FontWeight.Bold)
        Text(sc.s("final_task"))
    } }
}

@Composable
fun ProgressEvidence(d: JSONObject, s: AppState) {
    Ltr { Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Saved check performance",fontWeight=FontWeight.Bold)
        if(d.a("skill_performance").length()==0) Text("No saved exercise evidence yet.")
        d.a("skill_performance").objects().forEach { Text("${it.s("skill")}: ${it.s("accuracy")}% · ${it.optInt("checks")} different checks") }
        Text("Writing: ${d.o("writing_activity").optInt("submissions")} saved submissions")
        d.optJSONObject("applied_writing")?.let { a -> Text("Practical drafts: ${a.optInt("first_drafts")} · revisions: ${a.optInt("revisions")} · tasks attempted: ${a.optInt("tasks_attempted")}. Saved activity, not mastery.") }
            ?: Text("Practical writing summary unavailable, not zero.")
        Text("Listening: ${d.o("listening_activity").optInt("checked_exercises")} saved checks, not playback time")
        Text("Active days: ${d.o("consistency").optInt("active_days_7")}/7 · ${d.o("consistency").optInt("active_days_30")}/30")
        if(d.a("comparisons").length()==0) Text("Not enough different checks for comparison yet (six required per skill).")
        d.a("comparisons").objects().forEach { Text("${it.s("skill")}: ${it.s("previous_percent")}% → ${it.s("recent_percent")}% (${it.s("change_points")} points). ${it.s("basis")}") }
        var modules by remember { mutableStateOf(false) }
        TextButton(onClick={modules=!modules}) { Text("Module completion") }
        if(modules) d.a("modules").objects().forEach { Text("${it.s("title")}: ${it.optInt("completed")}/${it.optInt("total")}") }
        Text(d.s("coverage_note"))
    } }
}

@Composable
fun TemplateGuidance(t: JSONObject) {
    Ltr { Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(t.s("purpose"),fontWeight=FontWeight.Bold)
        Text(t.a("structure").strings().joinToString(" → "))
        t.a("professional_expressions").strings().forEach { Text(it) }
        t.a("grammar_mistakes").strings().forEach { Text(it) }
        Text(t.a("technical_vocabulary").strings().joinToString(" · "))
        if(t.s("fictional_example").isNotEmpty()) Text(t.s("fictional_example"))
    } }
}
