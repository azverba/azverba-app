package com.qenglish.app

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import com.qenglish.app.store.StoreHealth
import org.json.JSONObject

@Composable
fun Writing(m: AppModel, s: AppState) {
    var text by rememberSaveable { mutableStateOf("") }
    var doc by rememberSaveable { mutableStateOf("supplier_email") }
    var mode by rememberSaveable { mutableStateOf("teacher") }
    var result by remember { mutableStateOf<JSONObject?>(null) }
    var history by remember { mutableStateOf(JSONArray()) }
    var menu by remember { mutableStateOf(false) }
    fun loadHistory() {
        m.launch { history = JSONArray(m.repo.get("writing/submissions")) }
    }
    LaunchedEffect(Unit) {
        m.launch {
            text = m.repo.draft("writing")
            history = JSONArray(m.repo.get("writing/submissions"))
        }
    }
    Title(
        tr(s, "Writing Lab", "مختبر الكتابة"),
        tr(s, "Clear facts. Professional English.", "حقائق واضحة. وإنجليزي احترافي."),
    )
    Panel {
        Box {
            OutlinedButton(onClick = { menu = true }, enabled = !s.busy) {
                Text(doc.human() + " ▾")
            }
            // Feedback below belongs to one exact submission (text + doc + mode).
            // Any change invalidates it so a stale result never shows under new input.
            DropdownMenu(menu, { menu = false }) {
                listOf(
                        "supplier_email",
                        "followup_email",
                        "ncr",
                        "8d",
                        "capa",
                        "iqc_report",
                        "quality_report",
                        "rma_report",
                        "meeting_minutes",
                        "problem_statement",
                        "presentation",
                    )
                    .forEach { d ->
                        DropdownMenuItem(
                            text = { Text(d.human()) },
                            onClick = {
                                doc = d
                                result = null
                                menu = false
                            },
                        )
                    }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                mode == "teacher",
                {
                    mode = "teacher"
                    result = null
                },
                label = { Text(tr(s, "Teacher", "مدرّس")) },
            )
            FilterChip(
                mode == "editor",
                {
                    mode = "editor"
                    result = null
                },
                label = { Text(tr(s, "Editor", "محرّر")) },
            )
        }
        Ltr {
            OutlinedTextField(
                text,
                {
                    text = it
                    // Editing the draft invalidates the previous feedback panel.
                    if (result != null) result = null
                },
                label = { Text("Your report / email") },
                placeholder = { Text("Use fictional or anonymised work details…") },
                minLines = 6,
                maxLines = 16,
                modifier = Modifier.fillMaxWidth(),
                enabled = !s.busy,
            )
        }
        Text(
            tr(
                s,
                "AI may make mistakes. Check quantities, dates and technical conclusions before using any rewrite.",
                "الذكاء الاصطناعي ممكن يغلط. راجع الأرقام والتواريخ والنتائج الفنية قبل استخدام الصياغة.",
            ),
            fontSize = 12.sp,
        )
        Action(tr(s, "Review my writing", "راجع كتابتي"), !s.busy && text.trim().length >= 10) {
            m.launch {
                m.repo.draft("writing", text)
                // Clear before the call: on failure no earlier result stays on screen.
                result = null
                val raw =
                    m.repo.post(
                        "writing/evaluate",
                        obj("doc_type" to doc, "mode" to mode, "text" to text),
                    )
                result = JSONObject(raw)
                // The corrections he already paid attention to become his own drill material.
                MistakeBook.capture(m.repo, JSONObject(raw), text)
                // The review is done. The history list reloads without keeping the screen busy, so
                // the draft stays editable while it loads and if it never comes back.
                m.read { history = JSONArray(m.repo.get("writing/submissions")) }
            }
        }
        TextButton(
            onClick = {
                m.launch {
                    m.repo.draft("writing", text)
                    m.note("Draft saved on this phone.")
                }
            },
            enabled = !s.busy,
        ) {
            Text(tr(s, "Save draft offline", "احفظ مسودة على الموبايل"))
        }
    }
    result?.let { r ->
        val fb = r.o("feedback")
        if (r.has("facts_warning") && r.opt("facts_warning") != JSONObject.NULL)
            Panel { JsonText(r.opt("facts_warning")) }
        listOf("corrected_text","professional_text").forEach { key ->
            if(fb.has(key))Panel{
                Text(if(key=="corrected_text")tr(s,"Corrected text","النص المصحح")else tr(s,"Professional version","صياغة احترافية"),style=MaterialTheme.typography.titleMedium)
                Ltr{Text(fb.s(key))}
            }
        }
        if(fb.a("errors").length()>0)Panel{
            Text(tr(s,"Learn from the changes","اتعلّم من التصحيح"),style=MaterialTheme.typography.titleMedium)
            fb.a("errors").objects().forEach { change ->
                Ltr{Text(change.s("original")+" → "+change.s("corrected"),fontWeight=FontWeight.SemiBold)}
                Ltr{Text(change.s("rule_en"))}
                if(s.arabic)Text(change.s("explanation_ar"))
                HorizontalDivider()
            }
        }
        if(fb.has("followup_exercise"))Panel{
            Text(tr(s,"Practise next","التدريب الجاي"),style=MaterialTheme.typography.titleMedium)
            Ltr{Text(fb.o("followup_exercise").s("scenario"),fontWeight=FontWeight.SemiBold)}
            Ltr{Text(fb.o("followup_exercise").s("task"))}
        }
        if (r.a("questions_for_author").length() > 0)
            Panel {
                Text("Please confirm", fontWeight = FontWeight.Bold)
                JsonText(r.a("questions_for_author"))
            }
        // Honest presentation: a handful of words cannot support dimension scores.
        // The submission and qualitative feedback above are unaffected.
        val wordCount = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        if (fb.has("scores") && wordCount < 3)
            Panel {
                Text(tr(s, "No scores for such a short text", "مفيش درجات لنص قصير كده"), style = MaterialTheme.typography.titleMedium)
                Text(
                    tr(
                        s,
                        "A number here would be a guess, not a measurement. The suggestions above still apply.",
                        "أي رقم هنا هيبقى تخمين مش قياس. الاقتراحات اللي فوق لسه سارية.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        else if(fb.has("scores"))Panel{
            Text(tr(s,"AI review indicators","مؤشرات المراجعة الآلية"),style=MaterialTheme.typography.titleMedium)
            Text(tr(s,"For this text only, not your overall level or technical approval.","للنص ده فقط، مش مستواك العام أو موافقة فنية."),style=MaterialTheme.typography.bodySmall)
            val scores=fb.o("scores")
            scores.keys().forEach { key ->
                Ltr { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(key.human());Text(scores.s(key)+" / 100")} }
                LinearProgressIndicator(progress={(scores.optDouble(key)/100).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
            }
        }
    }
    WritingTools(m, s, text, doc) { d, x ->
        doc = d
        text = x
        result = null
    }
    CloudCopy(m,s,"writing-draft",obj("text" to text,"doc_type" to doc)) { copy ->
        text=copy.s("text");doc=copy.s("doc_type");result=null
        m.repo.draft("writing",text)
    }
    Panel {
        Text(
            tr(s, "Saved writing", "كتاباتك المحفوظة"),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        if (history.length() == 0)
            Text(
                tr(
                    s,
                    "Your submitted writing will appear here, including work from the web.",
                    "كتاباتك اللي بتتبعت هتظهر هنا، حتى اللي على الموقع.",
                )
            )
        history.objects().take(20).forEach { h ->
            TextButton(
                onClick = {
                    // The panel below belongs to one exact submission. Drop the previous one before
                    // the fetch, so a slow or failed read can never leave another submission's
                    // correction on screen under this click.
                    result = null
                    m.launch { result = JSONObject(m.repo.get("writing/submissions/${h.s("id")}")) }
                },
                enabled = !s.busy,
            ) {
                Text("${h.s("doc_type").human()} · ${h.s("created_at").take(10)}")
            }
        }
    }
}

@Composable
fun Conversation(m: AppModel, s: AppState) {
    var scenarios by remember { mutableStateOf(JSONArray()) }
    var history by remember { mutableStateOf(JSONArray()) }
    var session by remember { mutableStateOf<JSONObject?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var pendingText by rememberSaveable { mutableStateOf("") }
    var pendingId by rememberSaveable { mutableStateOf("") }
    var startId by rememberSaveable { mutableStateOf("") }
    var startScenario by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        m.launch {
            scenarios = JSONArray(m.repo.cacheGet("conversations/scenarios").first)
            history = JSONArray(m.repo.get("conversations"))
        }
    }
    Title(
        tr(s, "Business conversation", "محادثات الشغل"),
        tr(
            s,
            "A fictional workplace partner. Real language practice.",
            "شخصية شغل افتراضية. وتدريب لغة حقيقي.",
        ),
    )
    Text(
        tr(
            s,
            "Your replies go to the app's AI provider. Do not share confidential work data. Feedback is not technical approval or an official level.",
            "ردودك بتروح لمزوّد الذكاء الاصطناعي. متشاركش أسرار شغلك. التصحيح مش اعتماد فني أو شهادة مستوى.",
        ),
        fontSize = 12.sp,
    )
    if (session == null) {
        scenarios.objects().forEach { sc ->
            Panel {
                Text(
                    if (s.arabic) sc.s("title_ar") else sc.s("title"),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(if (s.arabic) sc.s("goal_ar") else sc.s("goal"))
                var guidance by remember(sc.s("id")) { mutableStateOf(false) }
                TextButton(onClick = { guidance = !guidance }) {
                    Text(
                        tr(s, "No-AI practice: guidance and model", "تدريب بدون AI: إرشادات ونموذج")
                    )
                }
                if (guidance) {
                    ScenarioStudy(sc, s)
                }
                Action(tr(s, "Start conversation", "ابدأ المحادثة"), !s.busy) {
                    m.launch {
                        if (startScenario != sc.s("id")) {
                            startId = UUID.randomUUID().toString()
                            startScenario = sc.s("id")
                        }
                        session =
                            JSONObject(
                                m.repo.post(
                                    "conversations",
                                    obj("scenario_id" to sc.s("id"), "client_id" to startId),
                                )
                            )
                        text = m.repo.draft("conversation:${session!!.o("conversation").s("id")}")
                        pendingId = ""
                    }
                }
            }
        }
        Panel {
            Text("Saved sessions", fontWeight = FontWeight.Bold)
            history.objects().forEach { h ->
                TextButton(
                    enabled = !s.busy,
                    onClick = {
                        m.launch {
                            session = JSONObject(m.repo.get("conversations/${h.s("id")}"))
                            text = m.repo.draft("conversation:${h.s("id")}")
                            pendingId = ""
                        }
                    },
                ) {
                    Text(
                        "${h.s("scenario").human()} · ${h.optInt("turns")} replies · ${h.s("started_at").take(10)}"
                    )
                }
            }
        }
    }
    session?.let { ss ->
        val cid = ss.o("conversation").s("id")
        val sc = ss.o("scenario")
        Panel {
            Text(if (s.arabic) sc.s("title_ar") else sc.s("title"), fontWeight = FontWeight.Bold)
            Text(sc.s("facts"))
            Text("Useful language: " + sc.a("vocabulary").strings().joinToString(" · "))
            Text(sc.s("instructions"))
            sc.a("expected_expressions").strings().forEach { Text(it) }
            Text("Model answer: " + sc.s("model_answer"))
            TextButton(
                onClick = {
                    session = null
                    startScenario = ""
                    m.launch { history = JSONArray(m.repo.get("conversations")) }
                },
                enabled = !s.busy,
            ) {
                Text("All scenarios")
            }
        }
        ss.a("messages").objects().forEach { msg ->
            Panel {
                Text(
                    if (msg.s("role") == "user") "YOU" else sc.s("role").uppercase(),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Ltr { Text(msg.s("content")) }
                if (msg.s("role") == "assistant") SpeakButton(msg.s("content"), s, m.repo)
                ss.a("feedback")
                    .objects()
                    .firstOrNull { it.s("message_id") == msg.s("id") }
                    ?.let { f ->
                        val fb = f.o("feedback")
                        Text("Feedback", fontWeight = FontWeight.Bold)
                        Text(fb.s("strength"))
                        JsonText(fb.opt("scores"))
                        fb.a("corrections").objects().forEach { c ->
                            Text("${c.s("original")} → ${c.s("corrected")}")
                            Text(if (s.arabic) c.s("why_ar") else c.s("why_en"), fontSize = 13.sp)
                        }
                        Text("Your reply with corrections", fontWeight = FontWeight.Bold)
                        Text(fb.s("better_reply"))
                        if (fb.a("facts_warning").length() > 0)
                            Text(
                                "Check missing facts: " +
                                    fb.a("facts_warning").strings().joinToString()
                            )
                        Text(if (s.arabic) fb.s("tip_ar") else fb.s("tip_en"))
                    }
            }
        }
        if (
            ss.o("conversation").s("ended_at").isEmpty() &&
                ss.a("messages").objects().count { it.s("role") == "user" } < 20
        )
            Panel {
                VoiceRecorder(m, s, "speech/transcribe") { r ->
                    text = (text + " " + r.s("text")).trim()
                }
                Ltr {
                    OutlinedTextField(
                        text,
                        { text = it },
                        label = { Text("Your reply in English") },
                        minLines = 3,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !s.busy,
                    )
                }
                Text(
                    "Check the transcription before sending. ${text.length}/2500",
                    fontSize = 12.sp,
                )
                Action(
                    tr(s, "Send reply", "إرسال الرد"),
                    !s.busy && text.trim().length in 2..2500,
                ) {
                    m.launch {
                        m.repo.draft("conversation:$cid", text)
                        if (pendingText != text.trim() || pendingId.isEmpty()) {
                            pendingId = UUID.randomUUID().toString()
                            pendingText = text.trim()
                        }
                        session =
                            JSONObject(
                                m.repo.post(
                                    "conversations/$cid/messages",
                                    obj("text" to pendingText, "client_id" to pendingId),
                                )
                            )
                        text = ""
                        pendingId = ""
                        m.repo.draft("conversation:$cid", "")
                    }
                }
                Row {
                    TextButton(
                        onClick = {
                            m.launch {
                                m.repo.draft("conversation:$cid", text)
                                m.note("Draft saved on this phone.")
                            }
                        },
                        enabled = !s.busy,
                    ) {
                        Text("Save draft")
                    }
                    TextButton(
                        onClick = {
                            m.launch {
                                session = JSONObject(m.repo.post("conversations/$cid/finish"))
                                startScenario = ""
                            }
                        },
                        enabled = !s.busy,
                    ) {
                        Text("Finish session")
                    }
                }
            }
        else Empty("Session saved for review. Choose another scenario to practise again.")
    }
}

@Composable
fun VoiceRecorder(m: AppModel, s: AppState, path: String, onResult: (JSONObject) -> Unit) {
    val context = LocalContext.current
    var recording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf("") }
    fun start() {
        try {
            val f = File.createTempFile("voice-", ".m4a", context.cacheDir)
            val r =
                if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context)
                else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64000)
            r.setAudioSamplingRate(44100)
            r.setMaxDuration(90000)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = f
            recording = true
            error = ""
        } catch (e: Exception) {
            recorder?.release()
            recorder = null
            file?.delete()
            error = "Cannot start microphone. Check Android microphone permission."
        }
    }
    fun stop() {
        val r = recorder
        try {
            r?.stop()
            r?.release()
            recorder = null
            recording = false
            val f = file ?: return
            m.launch {
                try {
                    onResult(m.repo.audio(path, f))
                } finally {
                    f.delete()
                }
            }
        } catch (e: Exception) {
            r?.release()
            recorder = null
            recording = false
            file?.delete()
            error = "Recording was too short. Speak for a few seconds and retry."
        }
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (allowed) start() else error = "Microphone permission denied. You can type instead."
        }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            recorder?.release()
            file?.delete()
        }
    }
    LaunchedEffect(recording) {
        if (recording) {
            kotlinx.coroutines.delay(85000)
            if (recording) stop()
        }
    }
    OutlinedButton(
        onClick = {
            if (recording) stop()
            else if (
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            )
                start()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        },
        enabled = !s.busy,
    ) {
        Text(
            if (recording) tr(s, "■ Stop & transcribe", "■ وقف وحوّل لنص")
            else tr(s, "● Speak your reply", "● سجّل ردك")
        )
    }
    if (recording)
        Text("Recording… stop within 85 seconds", color = MaterialTheme.colorScheme.error)
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
}

@Composable
fun Speaking(m: AppModel, s: AppState) {
    var target by rememberSaveable {
        mutableStateOf("We have placed lot MB-204 on hold pending the supplier's 8D report.")
    }
    var result by remember { mutableStateOf<JSONObject?>(null) }
    Title(
        tr(s, "Speaking check", "تدريب الكلام"),
        tr(s, "Practise clear workplace phrases.", "اتدرّب على جمل واضحة للشغل."),
    )
    Panel(accent=true) {
        Text(tr(s,"01 / Choose your phrase","01 / اختار الجملة"),style=MaterialTheme.typography.labelLarge)
        Ltr {
            OutlinedTextField(
                target,
                { target = it },
                label = { Text("Phrase to read (3-300 characters)") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(tr(s,"02 / Listen, then read aloud","02 / اسمع، وبعدين اقرأ بصوتك"),style=MaterialTheme.typography.titleMedium)
        SpeakButton(target, s, m.repo)
        if (target.length in 3..300)
            VoiceRecorder(
                m,
                s,
                "speech/check?target=" + java.net.URLEncoder.encode(target, "UTF-8"),
            ) {
                result = it
            }
        Text(
            tr(
                s,
                "Compares recognised words with the target. It does not judge accent or exact sounds, and is not a pronunciation score.",
                "بيقارن الكلمات اللي اتفهمت بالنص. مش بيقيّم اللكنة أو الأصوات ومش درجة نطق.",
            ),
            fontSize = 12.sp,
        )
    }
    result?.let { r -> Panel {
        Text(tr(s,"What the recogniser heard","الكلمات اللي النظام سمعها"),style=MaterialTheme.typography.titleLarge)
        if(r.has("match_percent"))Text("${r.optInt("match_percent")}% "+tr(s,"words matched","تطابق كلمات"),style=MaterialTheme.typography.headlineMedium)
        Ltr { Text(r.s("heard").ifBlank { "—" },style=MaterialTheme.typography.bodyLarge) }
        r.a("target_words").objects().forEach { word -> Ltr { Text(word.s("word")+" · "+when(word.s("status")){"ok"->"Recognised";"wrong"->"Heard: "+word.s("heard");else->"Not recognised"},color=if(word.s("status")=="ok")MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) } }
        Text(r.s("note"),style=MaterialTheme.typography.bodySmall)
        var raw by remember { mutableStateOf(false) }
        TextButton(onClick={raw=!raw}){Text(tr(s,"All returned details","كل التفاصيل المسترجعة"))}
        if(raw)JsonText(r)
    } }
}

@Composable
fun Vocabulary(m: AppModel, s: AppState) {
    var cards by remember { mutableStateOf(JSONArray()) }
    var show by rememberSaveable { mutableStateOf(false) }
    fun load() {
        m.launch {
            cards = JSONArray(m.repo.cacheGetWaking("vocab/due",{m.note(it)},{fresh->cards=JSONArray(fresh)}).first)
            show = false
        }
    }
    LaunchedEffect(Unit) { load() }
    Title(
        tr(s, "Words that stay with you", "مصطلحات تفتكرها"),
        "Spaced repetition · Recall before revealing",
    )
    if (cards.length() == 0 && !s.busy)
        Panel {
            Text("No cards due. Enrol the quality-engineering collection to start.")
            Action("Add quality vocabulary", !s.busy) {
                m.launch {
                    m.repo.post("vocab/collections/quality/enroll")
                    cards = JSONArray(m.repo.cacheGetWaking("vocab/due",{m.note(it)},{fresh->cards=JSONArray(fresh)}).first)
                    if (cards.length() == 0) m.note("No due cards in this collection right now.")
                }
            }
        }
    cards.objects().firstOrNull()?.let { c ->
        Panel {
            Text(tr(s,"RECALL BEFORE REVEALING","افتكر قبل فتح الإجابة"),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
            Ltr { Text(c.s("term"), fontSize = 32.sp, fontWeight = FontWeight.Bold) }
            SpeakButton(c.s("term"), s, m.repo)
            Action(if (show) "Hide answer" else "Reveal meaning", !s.busy) { show = !show }
            if (show) {
                Text(c.s("arabic"), fontSize = 22.sp)
                Ltr { Text(c.s("definition"));Text(c.s("example"));Text(c.s("professional_use")) }
                Text("How well did you recall it?", fontWeight = FontWeight.Bold)
                listOf(1 to "Again", 3 to "Hard", 4 to "Good", 5 to "Easy").forEach { (q, label) ->
                    OutlinedButton(
                        onClick = {
                            m.launch {
                                m.repo.post(
                                    "vocab/cards/${c.s("card_id")}/review",
                                    obj("quality" to q, "client_id" to UUID.randomUUID().toString()),
                                )
                                cards = JSONArray(m.repo.cacheGetWaking("vocab/due",{m.note(it)},{fresh->cards=JSONArray(fresh)}).first)
                                show = false
                            }
                        },
                        enabled = !s.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(label)
                    }
                }
            }
        }
    }
    TextButton(onClick = { load() }, enabled = !s.busy) { Text("Refresh due cards") }
    VocabularyLibrary(m, s)
}

@Composable
fun Settings(m: AppModel, s: AppState, onWelcome: () -> Unit = {}, onSignIn: () -> Unit = {}) {
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf("60") }
    var queued by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    // A crash on his phone leaves one file behind. He can save it and send it, which is the only
    // way to hear about a crash that only happens on his device.
    val lastError = remember { CrashLog.read(context) }
    if (lastError.isNotEmpty()) {
        var saved by remember { mutableStateOf("") }
        val saveError =
            rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
                if (uri != null)
                    m.launch {
                        withContext(Dispatchers.IO) {
                            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                                it.write(lastError)
                            }
                        }
                        saved =
                            tr(
                                s,
                                "Saved. Send that file to us and it tells us the exact line that failed.",
                                "اتحفظ. ابعتهولنا وهو بيقولنا السطر اللي فشل بالظبط.",
                            )
                    }
            }
        Panel {
            Text(
                tr(s, "The app recorded an error on this phone", "البرنامج سجل خطأ على الموبايل"),
                fontWeight = FontWeight.Bold,
            )
            Text(
                tr(
                    s,
                    "It stays on this phone and is not sent anywhere by the app. Save it and send it to us.",
                    "محفوظ على الموبايل ومش بيتبعت لوحده. احفظه وابعتهولنا.",
                ),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = { saveError.launch("Azverba-last-error.txt") },
                enabled = !s.busy,
                modifier = Modifier.qeTag("settings-save-error"),
            ) {
                Text(tr(s, "Save the error file", "احفظ ملف الخطأ"))
            }
            if (saved.isNotEmpty()) Text(saved, fontSize = 12.sp)
        }
    }
    LaunchedEffect(s.signedIn) {
        // Signed out there is no account profile to fetch; the phone's own settings still work.
        if (!s.signedIn) return@LaunchedEffect
        m.read {
            queued = m.repo.queued()
            profile = JSONObject(m.repo.get("me/profile"))
            name = profile?.s("display_name") ?: ""
            target = profile?.s("daily_target_minutes") ?: "60"
        }
    }
    // A document that would not parse is shown here instead of looking like an empty history.
    val broken = StoreHealth.all
    if (broken.isNotEmpty())
        Panel {
            Text(
                tr(s, "One of your saved files would not load", "فيه ملف من المحفوظ عندك مش بيتقرأ"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                tr(
                    s,
                    "Your other files are fine. Nothing was deleted; the app kept the file and shows what failed below.",
                    "باقي الملفات سليمة. مفيش حاجة اتمسحت؛ البرنامج حافظ الملف وبيقولك اللي فشل تحت.",
                ),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            broken.forEach { problem ->
                Text("${problem.path} · v${problem.version} · ${problem.reason}", fontSize = 12.sp, modifier = Modifier.qeTag("store-problem"))
            }
        }
    Title(tr(s, "Make it yours", "ظبّطه على راحتك"))
    Panel {
        Text(tr(s, "Your account", "حسابك"), fontWeight = FontWeight.Bold)
        if (s.signedIn) {
            Text(
                tr(
                    s,
                    "Signed in. Your work on this phone is kept and synced with your QEnglish account.",
                    "انت داخل بحسابك. شغلك على الموبايل محفوظ ومتزامن مع حساب QEnglish.",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { m.launch { m.note("Synced ${m.repo.sync()} saved answers.") }; queued = 0 }, enabled = !s.busy) {
                    Text(tr(s, "Sync now", "زامن دلوقتي"))
                }
                OutlinedButton(onClick = { m.logout() }, enabled = !s.busy, modifier = Modifier.qeTag("settings-sign-out")) {
                    Text(tr(s, "Sign out", "خروج"))
                }
            }
            Text(
                tr(s, "Signing out keeps everything you did on this phone.", "الخروج بيسيب كل حاجة عملتها على الموبايل زي ما هي."),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                tr(
                    s,
                    "You are using Azverba on this phone, with no account. Everything works and your progress is saved here.",
                    "انت بتستخدم Azverba على الموبايل من غير حساب. كل حاجة شغالة وتقدمك محفوظ هنا.",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onSignIn, enabled = !s.busy, modifier = Modifier.qeTag("settings-sign-in")) {
                Text(tr(s, "Sign in to sync (optional)", "دخول للمزامنة (اختياري)"))
            }
            Text(
                tr(
                    s,
                    "Signing in brings your existing QEnglish history to this phone. You can sign out again at any time.",
                    "الدخول بيجيب تاريخ حساب QEnglish على الموبايل. وتقدر تخرج في أي وقت.",
                ),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    ReminderSettings()
    Panel {
        Text("Language / اللغة", fontWeight = FontWeight.Bold)
        Row {
            FilterChip(
                !s.arabic,
                { m.language(false) },
                label = { Text("English") },
                enabled = !s.busy,
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                s.arabic,
                { m.language(true) },
                label = { Text("العربية") },
                enabled = !s.busy,
            )
        }
        Text(tr(s, "Appearance", "المظهر"), fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("system", "light", "dark").forEach { t ->
                FilterChip(
                    s.theme == t,
                    { m.theme(t) },
                    label = { Text(if(s.arabic)when(t){"system"->"حسب الجهاز";"light"->"فاتح";else->"داكن"}else t.human()) },
                    enabled = !s.busy,
                )
            }
        }
    }
    Panel {
        Text(tr(s,"Find your way around","اتعرف على التطبيق"),fontWeight=FontWeight.Bold)
        Text(tr(s,"A short introduction to lessons and practice. Replay it any time.","جولة سريعة تعرفك على الدروس والتدريبات، تقدر تفتحها في أي وقت."),color=MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick=onWelcome,enabled=!s.busy){Text(tr(s,"Replay welcome tour","شوف المقدمة تاني"))}
    }
    Panel {
        OutlinedTextField(
            name,
            { name = it },
            label = { Text(tr(s,"Display name","الاسم")) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            target,
            { target = it.filter { c -> c.isDigit() }.take(3) },
            label = { Text(tr(s,"Daily target minutes (10-240)","هدفك اليومي بالدقائق (10-240)")) },
            modifier = Modifier.fillMaxWidth(),
        )
        Action(tr(s, "Save profile", "احفظ البيانات"), !s.busy && target.toIntOrNull() in 10..240) {
            m.launch {
                profile =
                    JSONObject(
                        m.repo.put(
                            "me/profile",
                            obj(
                                "display_name" to name,
                                "daily_target_minutes" to target.toInt(),
                                "ui_language" to if (s.arabic) "ar" else "en",
                                "theme" to s.theme,
                            ),
                        )
                    )
                m.note("Profile saved to your shared account.")
            }
        }
    }
    Panel {
        Text("Offline & sync", fontWeight = FontWeight.Bold)
        Ltr { Text(
            "$queued saved responses waiting. Original reading content is packaged. Progress and drafts stay on this phone, with or without an account, and are not cleared by signing out. External resources, AI, reviews and confirmed completion need internet and a signed-in account."
        ) }
        Action("Sync saved responses", !s.busy) {
            m.launch {
                val n = m.repo.sync()
                queued = m.repo.queued()
                m.note("Synced $n answers. Open the lesson to refresh your progress.")
            }
        }
    }
    Panel {
        Text("Azverba ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Bold)
        Text(
            tr(s,"Same account and learning history as the web. AI feedback is for learning, not technical approval. Use fictional information. Create new accounts on the web.","نفس حسابك وتقدمك على الموقع. ملاحظات الذكاء الاصطناعي للتعلّم، مش موافقة فنية. استخدم بيانات خيالية، والحسابات الجديدة بتتعمل من الموقع.")
        )
        DeveloperCredit()
        External("https://qenglish-web.vercel.app/", tr(s,"Open web app","افتح الموقع"))
    }
}
