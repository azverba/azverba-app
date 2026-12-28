package com.qenglish.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun PracticeStudio(m: AppModel, s: AppState,onInspection:()->Unit={},onInvestigation:()->Unit={},onHandoff:()->Unit={},onSystems:()->Unit={}) {
    val context = LocalContext.current
    val catalog = remember {
        val legacy=JSONObject(context.assets.open("practice05.json").bufferedReader().use { it.readText() })
        val strand=JSONObject(context.assets.open("practice06.json").bufferedReader().use { it.readText() })
        strand.a("units").objects().forEach { legacy.a("units").put(it) }
        legacy.put("note",strand.s("note"))
    }
    val coachCatalog = remember { JSONObject(context.assets.open("sentence_coach07.json").bufferedReader().use { it.readText() }) }
    val units = remember { (0 until catalog.a("units").length()).map { catalog.a("units").getJSONObject(it) } }
    var unitId by rememberSaveable { mutableStateOf(units.first().s("id")) }
    val unit = units.first { it.s("id") == unitId }
    var text by rememberSaveable { mutableStateOf("") }
    var answerText by rememberSaveable { mutableStateOf("{}") }
    var reflection by rememberSaveable { mutableStateOf("") }
    var stage by rememberSaveable { mutableStateOf("first") }
    var baseline by rememberSaveable { mutableStateOf("") }
    var pendingId by rememberSaveable { mutableStateOf("") }
    var pendingSignature by rememberSaveable { mutableStateOf("") }
    var loaded by remember { mutableStateOf("") }
    var checked by remember { mutableStateOf<JSONObject?>(null) }
    var history by remember { mutableStateOf(JSONArray()) }
    var historyError by remember { mutableStateOf("") }
    var stale by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var exposure by rememberSaveable { mutableStateOf("unknown") }
    var practiceSummary by remember { mutableStateOf<JSONObject?>(null) }
    var summaryStale by remember { mutableStateOf(false) }
    var showStrand by rememberSaveable { mutableStateOf(false) }
    var showModel by rememberSaveable { mutableStateOf(false) }
    var expandedHistory by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    fun saveCommand(block:suspend()->Unit) {
        m.launch {
            try {block()} catch(e:Exception) {
                if(e is CancellationException) throw e
                notice=tr(s,"Not saved to the cloud. Your draft remains local. ","لم يتم الحفظ في السحابة، المسودة لسه محلية. ")+(e.message?:"Retry when connected.")
            }
        }
    }

    val draftKey = "practice05:$unitId"
    LaunchedEffect(unitId) {
        loaded = ""; checked = null; showModel = false; notice = ""; stage = "first"; baseline = ""; history = JSONArray(); historyError = ""
        val d = runCatching { JSONObject(m.repo.draft(draftKey).ifBlank { "{}" }) }.getOrDefault(JSONObject())
        text = d.s("text"); exposure = d.s("model_exposure").takeIf { it in listOf("opened_before_save","not_opened_in_session","unknown") } ?: if(text.isBlank()) "not_opened_in_session" else "unknown"; answerText = d.optJSONObject("answers")?.toString() ?: "{}"; reflection = d.s("reflection")
        pendingId = d.s("pendingId"); pendingSignature = d.s("pendingSignature"); loaded = unitId
        try {
            val (raw, cached) = m.repo.cacheGet("practice/attempts?unit_id=$unitId")
            history = JSONObject(raw).a("attempts"); stale = cached
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            historyError = e.message ?: "Cloud history unavailable. Local study still works."
        }
    }
    LaunchedEffect(unitId,history.toString()) {
        try { val (raw,cached)=m.repo.cacheGet("practice/summary");practiceSummary=JSONObject(raw);summaryStale=cached }
        catch(e:Exception){if(e is CancellationException)throw e;practiceSummary=null}
    }
    LaunchedEffect(text, answerText, reflection, exposure, pendingId, pendingSignature, loaded, unitId) {
        if (loaded == unitId) {
            try { m.repo.draft(draftKey, obj("text" to text, "answers" to JSONObject(answerText), "reflection" to reflection,
                "model_exposure" to exposure, "pendingId" to pendingId, "pendingSignature" to pendingSignature).toString()) }
            catch(e:Exception) { if(e is CancellationException) throw e; notice = "Local draft could not be saved. Copy it before leaving." }
        }
    }
    InspectionPathEntry(m,s,onSystems,path=3)
    InspectionPathEntry(m,s,onHandoff,path=2)
    InspectionPathEntry(m,s,onInvestigation,path=1)
    InspectionPathEntry(m,s,onInspection)
    Title(tr(s, "Practice Studio", "تدريب عملي"), tr(s, "Read. Recall. Draft. Revise.", "افهم. استرجع. اكتب. راجع."))
    Text(tr(s, "Six bridge lessons, not a complete six-level course. All material is fictional. No AI grading.", "ستة دروس انتقالية، مش كورس كامل لكل مستوى. كل الوقائع خيالية ومفيش تقييم ذكاء اصطناعي."))
    Panel {
        Text(tr(s, "Choose an editorial practice target", "اختار هدف التدريب اللغوي"), fontWeight = FontWeight.Bold)
        units.filter { !it.has("module_id") }.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { u ->
                    OutlinedButton(onClick = { unitId = u.s("id") }, enabled = !s.busy, modifier = Modifier.weight(1f)) {
                        Text((if(unitId == u.s("id")) "✓ " else "") + u.s("level"))
                    }
                }
            }
        }
        TextButton(onClick={showStrand=!showStrand},enabled=!s.busy) { Text(tr(s,"Linked B1/B2 writing strand: four modules","مسار كتابة B1/B2: أربع وحدات مترابطة")) }
        if(showStrand) units.filter { it.has("module_id") }.forEach { u ->
            OutlinedButton(onClick={unitId=u.s("id");showStrand=false},enabled=!s.busy,modifier=Modifier.fillMaxWidth()) { Text((if(unitId==u.s("id")) "✓ " else "")+u.s(if(s.arabic) "title_ar" else "title")) }
        }
        if(unit.has("requires_unit_id")&&!unit.isNull("requires_unit_id")) Text(tr(s,"Save the preceding first draft, and its revision before a fresh case. Reading and local drafting remain available.","الحفظ محتاج المسودة السابقة ومراجعتها قبل الحالة الجديدة. القراءة والكتابة المحلية متاحة."))
        Text(tr(s, "This choice does not assign you a CEFR level.", "الاختيار ده مش تقييم لمستواك."))
    }
    Panel {
        Text(tr(s, "01 / Understand the record", "01 / افهم السجل"), color = MaterialTheme.colorScheme.primary)
        Ltr { Text(unit.s("title"), style = MaterialTheme.typography.headlineSmall) }
        if(s.arabic) Text(unit.s("title_ar"), fontWeight = FontWeight.Bold)
        Ltr { Text(unit.s("objective")) }; if(s.arabic) Text(unit.s("objective_ar"))
        HorizontalDivider()
        Ltr { Text(unit.s("record")) }; if(s.arabic) Text(unit.s("record_ar"))
        if(unit.has("concept")) {
            Ltr { Text(unit.s("concept")) };if(s.arabic)Text(unit.s("concept_ar"))
            for(v in 0 until unit.a("vocabulary").length()) { val term=unit.a("vocabulary").getJSONArray(v);Ltr { Text(term.getString(0)+": "+term.getString(2)) };if(s.arabic)Text(term.getString(1)) }
            Text(tr(s,"Listening dialogue script","نص حوار الاستماع"),fontWeight=FontWeight.Bold)
            unit.a("listening_script").objects().forEach { line -> Ltr { Text(line.s("speaker")+": "+line.s("text")) } }
        }
        for(i in 0 until unit.a("grammar").length()) {
            val g = unit.a("grammar").getJSONArray(i)
            Ltr { Text(g.getString(0), fontWeight = FontWeight.Bold) }; Ltr { Text(g.getString(1)) }
            if(s.arabic) Text(g.getString(2))
        }
        Text(tr(s, "Examples in context", "أمثلة في السياق"), fontWeight = FontWeight.Bold)
        unit.a("examples").strings().forEach { Ltr { Text("• $it") } }
        Text(tr(s, "A common mistake and its limit", "خطأ شائع وحدوده"), fontWeight = FontWeight.Bold)
        unit.a("mistake").strings().forEachIndexed { i, line -> Ltr { Text((if(i == 0) "Review: " else "") + line) } }
    }
    coachCatalog.a("modules").objects().find { it.s("id")==unit.s("module_id") }?.let { coach ->
        val firstSaved=history.objects().any { it.s("stage")=="first" || it.optJSONObject("first_draft")!=null } || practiceSummary?.a("task_activity")?.objects()?.any { it.s("unit_id")==unitId && it.optInt("first_drafts")>0 }==true
        key(m.repo.owner,unitId) { SentenceCoach(m,s,coach,unit.s("step")=="transfer"&&!firstSaved) { exposure="opened_before_save" } }
    }
    Panel {
        Text(tr(s, "02 / Recall the evidence", "02 / استرجع الدليل"), color = MaterialTheme.colorScheme.primary)
        for(i in 0 until unit.a("questions").length()) {
            val q = unit.a("questions").getJSONArray(i)
            Ltr { OutlinedTextField(value = JSONObject(answerText).s(i.toString()), onValueChange = { value ->
                answerText = JSONObject(answerText).put(i.toString(), value.take(120)).toString(); checked = null
            }, label = { Text(q.getString(0)) }, enabled = !s.busy, modifier = Modifier.fillMaxWidth()) }
            checked?.a("retrieval")?.getJSONObject(i)?.let { r ->
                Text(if(r.optBoolean("detected")) tr(s, "Expected answer detected.", "الإجابة المحددة موجودة.") else tr(s, "Review your answer.", "راجع إجابتك."))
                if(s.arabic) Text(r.s("explanation_ar")) else Ltr { Text(r.s("explanation")) }
            }
        }
    }
    Panel {
        Text(tr(s, "03 / Draft, then revise", "03 / اكتب ثم راجع"), color = MaterialTheme.colorScheme.primary)
        Ltr { Text(unit.s("task")) }; if(s.arabic) Text(unit.s("task_ar"))
        Ltr { OutlinedTextField(value = text, onValueChange = { text = it.take(6000); checked = null; notice = "" },
            label = { Text(tr(s, "Your English draft, fictional data only", "مسودتك بالإنجليزي، ببيانات خيالية فقط")) },
            enabled = !s.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp), minLines = 7) }
        Text(tr(s, "Saved locally on this phone. No text upload until you choose Save to my account. Sign-out clears local data.",
            "المسودة بتتحفظ على الموبايل. النص مش بيترفع إلا بزر الحفظ في حسابك. الخروج يمسح البيانات المحلية."))
        OutlinedButton(onClick = { checked = PracticeChecks.check(unit, text, JSONObject(answerText), catalog.s("note")) }, enabled = !s.busy) {
            Text(tr(s, "Check features locally", "افحص السمات محليا"))
        }
        checked?.let { c ->
            Text(tr(s, "Detected features, not a language grade", "سمات اتوجدت، مش درجة لغة"), fontWeight = FontWeight.Bold)
            Ltr { Text("${c.optInt("word_count")} words") }
            for(i in 0 until c.a("checks").length()) {
                val r = c.a("checks").getJSONObject(i)
                Ltr { Text((if(r.optBoolean("detected")) "Detected: " else "Review: ") + r.s("label")) }
                Ltr { Text(r.s("detail"), style = MaterialTheme.typography.bodySmall) }
            }
            Text(tr(s, "Token presence does not prove correct meaning, negation, grammar or factual truth.", "وجود الكلمات والأرقام لا يثبت صحة المعنى أو النفي أو القواعد أو الحقائق."))
        }
        TextButton(enabled=unit.s("step")!="transfer" || history.objects().any { it.s("stage")=="first" || it.optJSONObject("first_draft")!=null } || practiceSummary?.a("task_activity")?.objects()?.any { it.s("unit_id")==unitId && it.optInt("first_drafts")>0 }==true,onClick = { showModel = !showModel; exposure="opened_before_save" }) { Text(tr(s, "Compare an annotated model", "قارن بنموذج مشروح")) }
        if(unit.s("step")=="transfer")Text(tr(s,"Fresh-case model unlocks after a cloud first-draft save. Informal practice, not a secure examination.","نموذج الحالة الجديدة بيظهر بعد حفظ مسودة أولى سحابية. ممارسة غير معتمدة، مش امتحان مؤمّن."))
        Text(tr(s,"Model state is client-reported, not proof of an unaided answer.","حالة النموذج مسجلة من الجلسة، مش إثبات إن الإجابة بدون مساعدة."))
        if(showModel) {
            Text(tr(s, "One possible response, not the only answer", "صياغة ممكنة، مش الإجابة الوحيدة"), fontWeight = FontWeight.Bold)
            Ltr { Text(unit.s("model")) }; unit.a("annotate").strings().forEach { Ltr { Text("• $it") } }
        }
        Text(unit.s(if(s.arabic) "revision_prompt_ar" else "revision_prompt"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = stage == "first", onClick = { stage = "first" }, enabled = !s.busy, label = { Text(tr(s, "First draft", "مسودة أولى")) })
            FilterChip(selected = stage == "revised", onClick = { stage = "revised" }, enabled = !s.busy, label = { Text(tr(s, "Revision", "مراجعة")) })
        }
        if(stage == "revised") {
            Text(tr(s, "Choose a saved first draft", "اختار مسودة أولى محفوظة"))
            val firstCandidates=history.objects().mapNotNull { h -> if(h.s("stage")=="first")h else h.optJSONObject("first_draft") }.distinctBy { it.s("client_id") }
            firstCandidates.forEach { h ->
                OutlinedButton(onClick={baseline=h.s("client_id")},enabled=!s.busy) {
                    Ltr { Text((if(baseline==h.s("client_id")) "✓ " else "")+h.s("created_at").ifBlank { "Saved first draft "+h.s("client_id").take(8) }) }
                }
            }
            if(history.length() == 0) Text(tr(s, "Save and sync a first draft before recording a revision.", "احفظ وزامن المسودة الأولى قبل تسجيل المراجعة."))
        }
        OutlinedTextField(value = reflection, onValueChange = { reflection = it.take(1000) }, enabled = !s.busy,
            label = { Text(tr(s, "What changed? What still needs review?", "إيه اللي اتغير وإيه اللي محتاج مراجعة؟")) },
            modifier = Modifier.fillMaxWidth(), minLines = 2)
        Action(tr(s, "Save text to my account", "احفظ النص في حسابي"), !s.busy && loaded == unitId && text.trim().length >= 10 && (stage != "revised" || (baseline.isNotBlank() && reflection.trim().length >= 5))) {
            saveCommand {
                var body = obj("unit_id" to unitId, "stage" to stage, "text" to text, "answers" to JSONObject(answerText),
                    "reflection" to reflection, "baseline_client_id" to if(stage == "revised") baseline else JSONObject.NULL)
                body.put("model_exposure",exposure).put("content_version",unit.optString("content_version","0.5.0")).put("rubric_version",unit.optString("rubric_version","0.5.0-features"))
                body=PracticeSaveCompatibility.originalBodyIfUnchanged(body,pendingSignature)
                val signature = body.toString()
                if(signature != pendingSignature || pendingId.isBlank()) { pendingSignature = signature; pendingId = UUID.randomUUID().toString() }
                body.put("client_id", pendingId)
                m.repo.draft(draftKey, obj("text" to text, "answers" to JSONObject(answerText), "reflection" to reflection,
                    "model_exposure" to exposure, "pendingId" to pendingId, "pendingSignature" to pendingSignature).toString())
                val result = JSONObject(m.repo.practiceAttempt(body))
                checked = PracticeChecks.check(unit, text, JSONObject(answerText), catalog.s("note"))
                if(result.optBoolean("queued")) {
                    notice = tr(s, "Saved on this phone. It will go to your account when you are back online.", "اتحفظت على الموبايل. هتروح لحسابك لما ترجع تتصل.")
                } else {
                    val (raw,cached) = m.repo.cacheGet("practice/attempts?unit_id=$unitId")
                    history = JSONObject(raw).a("attempts"); stale = cached; historyError = ""
                    notice = tr(s, "Saved to your account. This is practice history, not a mastery or CEFR score.", "اتحفظت في حسابك. ده سجل تدريب، مش إثبات إتقان أو درجة مستوى.")
                }
            }
        }
        OutlinedButton(onClick = { confirmClear = true }, enabled = !s.busy) { Text(tr(s, "Clear local draft", "امسح المسودة المحلية")) }
        if(notice.isNotBlank()) Text(notice)
    }
    CloudCopy(m,s,"practice05:$unitId",obj("text" to text,"answers" to JSONObject(answerText),"reflection" to reflection)) { copy ->
        exposure="unknown";text=copy.s("text");answerText=copy.o("answers").toString();reflection=copy.s("reflection");checked=null
        m.repo.draft(draftKey,obj("text" to text,"answers" to JSONObject(answerText),"reflection" to reflection).toString())
    }
    Panel {
        Text(tr(s,"Saved activity, not a language grade","نشاط محفوظ، مش درجة لغة"),fontWeight=FontWeight.Bold)
        practiceSummary?.let { a -> Text(tr(s,"First drafts: ${a.optInt("first_drafts")} · Revisions: ${a.optInt("revisions")} · Tasks attempted: ${a.optInt("tasks_attempted")}","مسودات أولى: ${a.optInt("first_drafts")} · مراجعات: ${a.optInt("revisions")} · مهام لها محاولات: ${a.optInt("tasks_attempted")}")) }
            ?: Text(tr(s,"Activity summary unavailable, not zero.","ملخص النشاط غير متاح، مش صفر."))
        if(summaryStale)Text(tr(s,"Cached activity, may be out of date.","نشاط مخزن، ممكن يكون قديم."))
        Text(tr(s,"Counts cover all saved attempts, not just the latest 20. No automatic CEFR change.","الأعداد من كل المحاولات المحفوظة، مش آخر 20 بس. مفيش تغيير تلقائي للمستوى."))
    }
    Panel {
        Text(tr(s, "04 / Your saved drafts and revisions", "04 / مسوداتك ومراجعاتك المحفوظة"), fontWeight = FontWeight.Bold)
        Text(tr(s, "Latest 20 cloud attempts for this unit, shared with the web. Lesson/CEFR completion is unchanged.", "آخر 20 محاولة سحابية للدرس ده، مشتركة مع الموقع. مفيش تغيير تلقائي في إكمال الدروس أو مستوى اللغة."))
        if(stale) Text(tr(s, "Cached history, may be out of date.", "سجل مخزن على الجهاز، ممكن يكون قديم."))
        if(historyError.isNotBlank()) Text(historyError)
        if(history.length() == 0 && historyError.isBlank()) Text(tr(s, "No cloud attempt saved yet.", "مفيش محاولة سحابية محفوظة لسه."))
        for(i in 0 until history.length()) {
            val h = history.getJSONObject(i)
            OutlinedButton(onClick = { expandedHistory = if(expandedHistory == h.s("id")) "" else h.s("id") }) {
                Ltr { Text("${h.s("stage")} / ${h.s("created_at")}") }
            }
            if(expandedHistory == h.s("id")) {
                h.optJSONObject("first_draft")?.let { first ->
                    Text(tr(s,"Saved first draft","المسودة الأولى المحفوظة"),fontWeight=FontWeight.Bold);Ltr { Text(first.s("text")) }
                    Text(tr(s,"Saved revision","المراجعة المحفوظة"),fontWeight=FontWeight.Bold)
                }
                Ltr { Text(h.s("text")) }
                Text(tr(s,"Model state (client-reported): ","حالة النموذج حسب الجلسة: ")+when(h.optString("model_exposure","unknown")) {
                    "opened_before_save" -> tr(s,"Opened before save","اتفتح قبل الحفظ")
                    "not_opened_in_session" -> tr(s,"Not opened in the recorded session","لم يفتح في الجلسة المسجلة")
                    else -> tr(s,"Not recorded or unknown","غير مسجل أو غير معروف")
                })
                h.optJSONObject("comparison")?.let { c ->
                    Ltr { Text("${c.optInt("first_word_count")} → ${c.optInt("revised_word_count")} words, not an improvement score") }
                    if(c.optBoolean("comparable_features")) c.a("feature_changes").objects().forEach { change -> Ltr { Text(change.s("label")+": "+change.optBoolean("before")+" → "+change.optBoolean("after")) } }
                    else Text(tr(s,"Older rubric version unavailable; no inferred feature comparison.","إصدار معايير المسودة القديمة غير مسجل؛ مفيش مقارنة سمات مفترضة."))
                }
                if(h.s("reflection").isNotBlank()) Text(h.s("reflection"))
            }
        }
    }
    Text(tr(s, "Levels are editorial targets. Not a complete curriculum, independent expert review, certification or technical approval.", "المستويات أهداف تحريرية. مش كورس كامل أو مراجعة متخصص أو شهادة أو موافقة فنية."), style = MaterialTheme.typography.bodySmall)
    if(confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text(tr(s, "Clear local draft?", "تمسح المسودة المحلية؟")) },
        text = { Text(tr(s, "Cloud attempts, cloud copies, local backups and queued saves will remain. Forget local backup separately. Use fictional data.", "المحاولات والنسخ السحابية والاحتياطية المحلية والردود المنتظرة للمزامنة هيفضلوا موجودين. امسح الاحتياطية المحلية بشكل منفصل. استخدم بيانات خيالية.")) },
        confirmButton = { TextButton(onClick = { text = ""; answerText = "{}"; reflection = ""; checked = null; notice = ""; pendingId = ""; pendingSignature = ""; confirmClear = false }) { Text(tr(s, "Clear", "امسح")) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(tr(s, "Keep", "احتفظ")) } })
}
