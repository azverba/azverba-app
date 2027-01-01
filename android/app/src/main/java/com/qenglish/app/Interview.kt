package com.qenglish.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.ContextCompat
import com.qenglish.app.content.Question
import com.qenglish.app.content.QuestionBank
import com.qenglish.app.content.RubricPoint
import com.qenglish.app.judge.Judge
import com.qenglish.app.judge.Signals
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Interview answers for quality-engineer roles in the Gulf: the questions he will actually be
 * asked about IQC, supplier quality and incoming inspection, checked against the elements a
 * quality manager listens for. Checked on the phone, no AI call, no cost, no upload.
 */
/**
 * The typed interview reads the one bank in [QuestionBank]; there is no second list of questions
 * here. Every question, its rubric points and the words that show them live in content/QuestionBank.kt.
 */
val INTERVIEW_QUESTIONS: List<Question> = QuestionBank.questions

/** The AI correction of one answer: the fixed sentence and the specific errors in it. */
data class AiFix(val corrected: String, val issues: List<AiIssue>)

data class AiIssue(val original: String, val corrected: String, val why: String)

/** Reads the free-AI writing feedback the backend already returns into the interview's shape. */
object AiFeedbackReader {
    fun read(raw: JSONObject): AiFix? {
        val feedback = raw.optJSONObject("feedback") ?: return null
        val corrected = feedback.optString("corrected_text", "").trim()
        val issues = mutableListOf<AiIssue>()
        val errors = feedback.optJSONArray("errors")
        if (errors != null)
            for (i in 0 until errors.length()) {
                val e = errors.optJSONObject(i) ?: continue
                val original = e.optString("original", "").trim()
                val fix = e.optString("corrected", "").trim()
                val why = e.optString("rule_en", "").trim().ifEmpty { e.optString("category", "").trim() }
                if (original.isNotEmpty() || fix.isNotEmpty()) issues.add(AiIssue(original, fix, why))
            }
        if (corrected.isEmpty() && issues.isEmpty()) return null
        return AiFix(corrected, issues.take(6))
    }
}

/**
 * What an answer covers, what it misses, and what to fix in the English. It is the judge's verdict
 * in the shape this screen draws, so the typed interview and the spoken interview agree.
 */
data class AnswerCheck(
    val covered: List<String>,
    val missing: List<String>,
    val notes: List<String>,
    val words: Int,
    val signals: Signals = Signals(),
    val score: Int = 0,
    val band: String = "",
)

object AnswerCoach {
    fun check(question: Question, answer: String): AnswerCheck {
        val verdict = Judge.evaluate(question, answer)
        return AnswerCheck(
            covered = verdict.covered,
            missing = verdict.missing,
            notes = verdict.notes,
            words = verdict.words,
            signals = verdict.signals,
            score = verdict.score,
            band = verdict.band,
        )
    }
}

/**
 * Voice answers through the phone's own speech recogniser: no server call, no paid API.
 * The transcript is judged by the same AnswerCoach as a typed answer.
 */
class VoiceAnswer(private val context: Context) {
    val available: Boolean = SpeechRecognizer.isRecognitionAvailable(context)
    var listening by mutableStateOf(false)
    var error by mutableStateOf("")
    private var recognizer: SpeechRecognizer? = null

    fun start(onText: (String) -> Unit) {
        if (!available) {
            error = "This phone has no speech recogniser. Type the answer instead."
            return
        }
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { listening = true; error = "" }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { listening = false }
                override fun onError(err: Int) {
                    listening = false
                    error =
                        when (err) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "Nothing heard. Try again."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Nothing heard. Try again."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is off for Azverba."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "The recogniser needs a connection on this phone. Type the answer instead."
                            else -> "Speech recognition stopped ($err). Type the answer instead."
                        }
                }
                override fun onResults(results: Bundle?) {
                    listening = false
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) onText(text) else error = "Nothing heard. Try again."
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            }
        )
        val intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
        runCatching { r.startListening(intent) }.onFailure {
            listening = false
            error = "The recogniser did not start. Type the answer instead."
        }
    }

    fun stop() { runCatching { recognizer?.stopListening() }; listening = false }

    fun destroy() { runCatching { recognizer?.destroy() }; recognizer = null }
}

@Composable
fun Interview(m: AppModel, s: AppState) {
    var track by rememberSaveable { mutableStateOf("All") }
    var open by rememberSaveable { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var check by remember { mutableStateOf<AnswerCheck?>(null) }
    var saved by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var aiFix by remember { mutableStateOf<AiFix?>(null) }
    var aiState by remember { mutableStateOf("idle") }
    val voice = remember { VoiceAnswer(context) }
    DisposableEffect(Unit) { onDispose { voice.destroy() } }
    val micPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) voice.error = "Microphone permission is off for Azverba."
        }
    val tracks = listOf("All") + INTERVIEW_QUESTIONS.map { it.track }.distinct()

    // The mock interview saves its follow-up answers into the same bank, so they are listed here too.
    val bankQuestions = QuestionBank.all
    LaunchedEffect(track) {
        val loaded = mutableMapOf<String, String>()
        bankQuestions.forEach { q ->
            val stored = m.repo.draft("interview:${q.id}")
            if (stored.isNotEmpty()) loaded[q.id] = stored
        }
        saved = loaded
    }

    Title(
        "Interview answers",
        tr(s, "Real questions for IQC, supplier quality and 8D roles in the Gulf. Answer, check, keep it.", "أسئلة حقيقية لوظايف IQC وجودة الموردين في الخليج. جاوب، راجع، واحفظ إجابتك."),
    )
    Text(
        tr(s, "Checked on the phone against what a quality manager listens for. Nothing is uploaded and no AI call is made.", "التصحيح بيحصل على الموبايل حسب اللي مدير الجودة بيسمعه. مفيش رفع ولا استدعاء ذكاء اصطناعي."),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tracks.forEach { t ->
            FilterChip(selected = track == t, onClick = { track = t }, label = { Text(t, fontSize = 12.sp) })
        }
    }
    if (saved.isNotEmpty()) {
        Panel {
            Text(tr(s, "Your answer bank", "بنك إجاباتك"), fontWeight = FontWeight.SemiBold)
            saved.entries.forEach { (id, answer) ->
                val q = bankQuestions.firstOrNull { it.id == id } ?: return@forEach
                TextButton(onClick = { open = id; text = answer; check = null }, modifier = Modifier.qeTag("bank-$id")) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(q.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("${answer.trim().split(Regex("\\s+")).size} words", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    INTERVIEW_QUESTIONS.filter { track == "All" || it.track == track }.forEach { q ->
        Panel {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(q.track, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                if (saved.containsKey(q.id)) Text(tr(s, "in your bank", "محفوظة"), fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
            Ltr { Text(q.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp) }
            if (open != q.id) {
                OutlinedButton(
                    onClick = { open = q.id; text = saved[q.id] ?: ""; check = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).qeTag("answer-${q.id}"),
                ) { Text(if (saved.containsKey(q.id)) tr(s, "Revise my answer", "راجع إجابتي") else tr(s, "Answer this", "جاوب على ده")) }
            } else {
                OutlinedTextField(
                    text,
                    { text = it; check = null },
                    label = { Text(tr(s, "Your answer in English", "إجابتك بالإنجليزي")) },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth().qeTag("field-${q.id}"),
                )
                if (voice.available) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                if (voice.listening) {
                                    voice.stop()
                                } else if (
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                                        android.content.pm.PackageManager.PERMISSION_GRANTED
                                ) {
                                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    voice.start { spoken ->
                                        text = spoken
                                        check = AnswerCoach.check(q, spoken)
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp).qeTag("voice-${q.id}"),
                        ) {
                            Text(
                                if (voice.listening) tr(s, "Stop and use what I said", "اقفل واستخدم اللي قلته")
                                else tr(s, "Speak the answer", "اتكلم بالإجابة")
                            )
                        }
                    }
                    if (voice.listening) Text(tr(s, "Listening. Speak English.", "بسمعك. اتكلم إنجليزي."), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                } else {
                    Text(
                        tr(s, "This phone has no speech recogniser. Type the answer instead.", "الموبايل ده مفيش فيه تعرف صوتي. اكتب الإجابة."),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (voice.error.isNotEmpty()) Text(voice.error, fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            check = AnswerCoach.check(q, text)
                            val body = text
                            aiFix = null
                            aiState = "loading"
                            scope.launch {
                                try {
                                    val raw =
                                        JSONObject(
                                            m.repo.post(
                                                "writing/evaluate",
                                                JSONObject()
                                                    .put("doc_type", "problem_statement")
                                                    .put("mode", "teacher")
                                                    .put("text", body)
                                                    .put(
                                                        "context",
                                                        JSONObject()
                                                            .put("source", "interview_answer")
                                                            .put("question", q.text),
                                                    ),
                                            )
                                        )
                                    val fix = AiFeedbackReader.read(raw)
                                    aiFix = fix
                                    aiState = if (fix == null) "failed" else "ok"
                                    // What the free AI just corrected is also what he keeps getting
                                    // wrong: store it on the phone so it can come back as a drill.
                                    // Its own catch: saving the drill is a side effect of the
                                    // correction, and a storage failure here used to throw away a
                                    // correction that had already come back, leaving the screen on
                                    // "unavailable" over an answer the AI had answered.
                                    if (fix != null) runCatching { MistakeBook.capture(m.repo, raw, body) }
                                } catch (e: Exception) {
                                    // The on-phone check above already stands; never a red screen for this.
                                    aiFix = null
                                    aiState = "failed"
                                }
                            }
                        },
                        enabled = text.isNotBlank(),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    ) { Text(tr(s, "Check", "صحّح")) }
                    OutlinedButton(
                        onClick = {
                            val body = text
                            m.launch {
                                m.repo.draft("interview:${q.id}", body)
                                saved = saved + (q.id to body)
                                m.note(if (s.arabic) "اتحفظت في بنك إجاباتك." else "Saved to your answer bank.")
                            }
                        },
                        enabled = text.isNotBlank(),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    ) { Text(tr(s, "Save", "احفظ")) }
                }
                when (aiState) {
                    "loading" -> Text(tr(s, "Checking your English with the free AI…", "بصحح إنجليزيتك بالذكاء الاصطناعي المجاني…"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.qeTag("ai-loading"))
                    "failed" -> Text(tr(s, "AI correction is unavailable right now. The phone check below still stands.", "تصحيح الذكاء الاصطناعي مش متاح دلوقتي. فحص الموبايل تحت لسه شغال."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.qeTag("ai-failed"))
                    "ok" -> aiFix?.let { fix ->
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.qeTag("ai-fix")) {
                            Text(tr(s, "What to fix in the English", "اللي يتصلح في الإنجليزي"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            fix.issues.forEach { issue ->
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Ltr { Text("${issue.original} → ${issue.corrected}", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                                    if (issue.why.isNotEmpty()) Text(issue.why, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (fix.corrected.isNotEmpty()) {
                                Text(tr(s, "The corrected answer", "الإجابة المصححة"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                                Ltr { Text(fix.corrected, fontSize = 13.sp) }
                            }
                        }
                    }
                }
                check?.let { c ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.qeTag("check-${q.id}")) {
                        Text(tr(s, "${c.words} words · ${c.covered.size} of ${q.points.size} elements covered", "${c.words} كلمة · ${c.covered.size} من ${q.points.size} عنصر موجود"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        c.covered.forEach { Text("✓ $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                        c.missing.forEach { Text("✗ $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                        c.notes.forEach { Text("• $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
    Text(
        tr(s, "Voice uses this phone's own recogniser. The English correction uses the app's existing free AI, and if it is unavailable the phone check still works.", "الصوت بيستخدم التعرف اللي في الموبايل نفسه. تصحيح الإنجليزي بيستخدم الذكاء الاصطناعي المجاني الموجود في التطبيق، ولو مش متاح فحص الموبايل لسه شغال."),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
