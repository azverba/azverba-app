package com.qenglish.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.qenglish.app.content.Question
import com.qenglish.app.content.QuestionBank
import com.qenglish.app.content.QuestionKind
import com.qenglish.app.content.RubricPoint
import com.qenglish.app.judge.Bands
import com.qenglish.app.judge.Judge
import com.qenglish.app.judge.Signals
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.qenglish.app.store.Legacy
import com.qenglish.app.store.Store
import org.json.JSONObject

/**
 * Mock interview: a whole session, not a single question.
 *
 * He picks the role, the app asks six questions with a running timer, and the follow-up questions
 * are chosen from what he actually said (an answer that names 8D is followed by which step he
 * owned and what evidence he kept). At the end he gets a report card: a score, what he covered and
 * missed per question, the English fixes, and the three things to work on.
 *
 * Everything is decided on the phone. The only network call is the same free English correction the
 * rest of the app already uses, made once when he presses it on the report, and the report stands
 * without it.
 */
/** A role card on the mock screen. The names and the one-line descriptions come from [QuestionBank]. */
data class MockRole(val id: String, val en: String, val ar: String, val sub: String)

val MOCK_ROLES: List<MockRole> =
    QuestionBank.roles.map { id ->
        val label = QuestionBank.roleLabel(id)
        MockRole(id, label.first, label.second, QuestionBank.roleSub(id))
    }

/** One answered question in a session, exactly as the report card needs it. */
data class MockTurn(
    val qid: String,
    val question: String,
    val answer: String,
    val points: Int,
    val covered: List<String>,
    val missing: List<String>,
    val notes: List<String>,
    val words: Int,
    val seconds: Int,
    val signals: Signals = Signals(),
    /** The same score the judge gives this answer on any other screen. */
    val score: Int = Judge.score(if (points <= 0) 0.0 else covered.size.toDouble() / points, null, signals.hasNumber, words),
)

data class MockSession(
    val id: String,
    val role: String,
    val at: Long,
    val seconds: Int,
    val score: Int,
    val turns: List<MockTurn>,
)

object MockCoach {
    const val SIZE = 6

    fun track(role: String): String = QuestionBank.track(role)

    fun opening(role: String): Question = QuestionBank.opening(role)

    /** Every question a session can ask: the openings and the follow-ups. */
    fun allQuestions(): List<Question> =
        QuestionBank.all.filter { it.kind == QuestionKind.OPENING || it.kind == QuestionKind.FOLLOW_UP }

    private fun any(lower: String, vararg words: String) = words.any { lower.contains(it) }

    fun followUp(answer: String, asked: Set<String>): Question? {
        val signals = Judge.signals(null, answer)
        // A one-line answer is asked for the whole story first; otherwise the follow-up follows what he
        // actually said, and only a thin-but-real answer falls back to "that is thin".
        val order =
            listOf(
                "fu-short" to (signals.words < 8),
                "fu-8d-step" to signals.topics.contains(Signals.TOPIC_8D),
                "fu-sampling-number" to signals.samplingPlanNamed,
                "fu-audit-finding" to signals.topics.contains(Signals.TOPIC_AUDIT),
                "fu-containment" to signals.topics.contains(Signals.TOPIC_CONTAINMENT),
                "fu-root-cause" to signals.topics.contains(Signals.TOPIC_ROOT_CAUSE),
                "fu-team" to signals.weOverI,
                "fu-number" to signals.hasNumber,
                "fu-no-number" to !signals.hasNumber,
                "fu-short" to (signals.words < 30),
            )
        val id = order.firstOrNull { it.second && it.first !in asked }?.first ?: return null
        return QuestionBank.followUp(id)
    }

    /** The next fresh question from the bank for this role, skipping what the session already asked. */
    fun standard(role: String, asked: Set<String>): Question? =
        QuestionBank.forRole(role)
            .filter { it.kind == QuestionKind.QUESTION && it.id !in asked }
            .firstOrNull()

    fun next(role: String, answer: String, asked: Set<String>, lastKind: String): Question? =
        if (lastKind == "follow-up") standard(role, asked) else (followUp(answer, asked) ?: standard(role, asked))

    /** The session score is the mean of the answers' own scores, which the judge produced. */
    fun score(turns: List<MockTurn>): Int =
        if (turns.isEmpty()) 0 else turns.map { it.score }.average().toInt().coerceIn(0, 100)

    fun band(score: Int): String = Bands.of(score)

    fun bandAr(score: Int): String = Bands.ofAr(score)

    private val thirdPerson =
        mapOf(
            "names" to "name", "checks" to "check", "says" to "say", "separates" to "separate",
            "puts" to "put", "records" to "record", "contains" to "contain", "proves" to "prove",
            "gives" to "give", "shows" to "show", "mentions" to "mention", "owns" to "own",
            "explains" to "explain", "compares" to "compare", "ties" to "tie", "keeps" to "keep",
            "writes" to "write", "states" to "state", "walks" to "walk", "quantifies" to "quantify",
        )

    /** A rubric label turned into something he can act on. Notes are already sentences. */
    fun advice(label: String): String {
        val t = label.trim()
        if (t.isEmpty()) return t
        if (t.endsWith(".") || t.endsWith("!") || t.endsWith("?")) return t
        val first = t.substringBefore(' ')
        val rest = t.substringAfter(' ', "")
        val verb = thirdPerson[first]
        return if (verb != null) "Make sure you $verb${if (rest.isEmpty()) "" else " $rest"}." else "Cover $t."
    }

    /** The three things to work on: the most repeated misses, then the most repeated notes. */
    fun topThree(turns: List<MockTurn>): List<String> {
        val out = mutableListOf<String>()
        turns
            .flatMap { it.missing }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .forEach { if (out.size < 3) out.add(it.key) }
        turns
            .flatMap { it.notes }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .forEach { if (out.size < 3 && it.key !in out) out.add(it.key) }
        listOf(
            "Put one number in every answer: a rate, a lot size, or a date.",
            "Keep an answer between 60 and 120 words. Two minutes is the ceiling.",
            "Say \"I\" when the action was yours; the interviewer is hiring you.",
        ).forEach { if (out.size < 3 && it !in out) out.add(it) }
        return out.take(3)
    }
}

object MockStore {
    const val PATH = "mock/v1"
    const val MAX = 5
    /** The document's schema this code writes. Version 1 was the pre-envelope 0.30-0.32 shape. */
    const val VERSION = 2

    private val codec = Legacy.codec(PATH, VERSION, ::parseRaw, ::encodeRaw)

    /** The whole document, upgraded from an older one on the way. */
    fun parse(raw: String): List<MockSession> = Legacy.valueOf(Store.decode(codec, raw), emptyList())

    /** Reads the document through the store layer and writes back an upgraded one. */
    suspend fun load(repo: Repository): List<MockSession> =
        Store.load(codec, { repo.draft(PATH) }, { repo.draft(PATH, it) }) ?: emptyList()

    fun encode(value: List<MockSession>): String = Store.encode(codec, value)


    private fun parseRaw(raw: String): List<MockSession> =
        runCatching {
            val arr = JSONObject(raw).optJSONArray("sessions") ?: return emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val turns = mutableListOf<MockTurn>()
                val ta = o.optJSONArray("turns")
                if (ta != null)
                    for (j in 0 until ta.length()) {
                        val t = ta.optJSONObject(j) ?: continue
                        turns.add(
                            MockTurn(
                                qid = t.optString("qid"),
                                question = t.optString("question"),
                                answer = t.optString("answer"),
                                signals = Signals(hasNumber = t.optString("answer").any { ch -> ch.isDigit() }),
                                points = t.optInt("points"),
                                covered = t.optJSONArray("covered")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
                                missing = t.optJSONArray("missing")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
                                notes = t.optJSONArray("notes")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
                                words = t.optInt("words"),
                                seconds = t.optInt("seconds"),
                            )
                        )
                    }
                if (turns.isEmpty()) return@mapNotNull null
                MockSession(
                    id = o.optString("id", i.toString()),
                    role = o.optString("role", "iqc"),
                    at = o.optLong("at", 0L),
                    seconds = o.optInt("seconds"),
                    score = o.optInt("score"),
                    turns = turns,
                )
            }
        }.getOrDefault(emptyList())

    private fun encodeRaw(list: List<MockSession>): String {
        val arr = org.json.JSONArray()
        list.forEach { s ->
            val turns = org.json.JSONArray()
            s.turns.forEach { t ->
                turns.put(
                    JSONObject()
                        .put("qid", t.qid)
                        .put("question", t.question)
                        .put("answer", t.answer)
                        .put("points", t.points)
                        .put("covered", org.json.JSONArray(t.covered))
                        .put("missing", org.json.JSONArray(t.missing))
                        .put("notes", org.json.JSONArray(t.notes))
                        .put("words", t.words)
                        .put("seconds", t.seconds),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("role", s.role)
                    .put("at", s.at)
                    .put("seconds", s.seconds)
                    .put("score", s.score)
                    .put("turns", turns),
            )
        }
        return JSONObject().put("sessions", arr).toString()
    }

    fun add(list: List<MockSession>, session: MockSession): List<MockSession> =
        (listOf(session) + list.filter { it.id != session.id }).take(MAX)
}

private fun clock(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return (if (m < 10) "0$m" else "$m") + ":" + (if (s < 10) "0$s" else "$s")
}

@Composable
fun MockInterview(
    m: AppModel,
    s: AppState,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val voice = remember { VoiceAnswer(context) }
    DisposableEffect(Unit) { onDispose { voice.destroy() } }
    val micPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) voice.error = "Microphone permission is off for Azverba."
        }

    // The spoken interview is the same section: it takes over the whole screen while the call runs.
    var spoken by rememberSaveable { mutableStateOf(false) }
    if (spoken) {
        SpokenInterview(m, s, onExit = { spoken = false })
        return
    }

    var step by rememberSaveable { mutableStateOf("roles") }
    var role by rememberSaveable { mutableStateOf("") }
    var current by remember { mutableStateOf<Question?>(null) }
    var asked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var turns by remember { mutableStateOf<List<MockTurn>>(emptyList()) }
    var answer by remember { mutableStateOf("") }
    var startedAt by remember { mutableStateOf(0L) }
    var answerStart by remember { mutableStateOf(0L) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var report by remember { mutableStateOf<MockSession?>(null) }
    var history by remember { mutableStateOf<List<MockSession>>(emptyList()) }
    var aiState by remember { mutableStateOf("idle") }
    var aiFix by remember { mutableStateOf<AiFix?>(null) }

    LaunchedEffect(Unit) { history = MockStore.load(m.repo) }

    LaunchedEffect(step) {
        while (step == "session") {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    fun start(roleId: String) {
        val q = MockCoach.opening(roleId)
        role = roleId
        current = q
        asked = setOf(q.id)
        turns = emptyList()
        answer = ""
        startedAt = System.currentTimeMillis()
        answerStart = startedAt
        now = startedAt
        aiState = "idle"
        aiFix = null
        report = null
        step = "session"
    }

    fun finish(list: List<MockTurn>) {
        val session =
            MockSession(
                id = "mock-" + startedAt,
                role = role,
                at = startedAt,
                seconds = ((System.currentTimeMillis() - startedAt) / 1000).toInt(),
                score = MockCoach.score(list),
                turns = list,
            )
        report = session
        history = MockStore.add(history, session)
        val encoded = MockStore.encode(history)
        scope.launch { m.repo.draft(MockStore.PATH, encoded) }
        step = "report"
    }

    fun submit() {
        val q = current ?: return
        val text = answer.trim()
        if (text.isEmpty()) return
        val check = AnswerCoach.check(q, text)
        val turn =
            MockTurn(
                qid = q.id,
                question = q.text,
                answer = text,
                points = q.points.size,
                covered = check.covered,
                missing = check.missing,
                notes = check.notes,
                words = check.words,
                seconds = ((System.currentTimeMillis() - answerStart) / 1000).toInt().coerceAtLeast(0),
                signals = check.signals,
                score = check.score,
            )
        val list = turns + turn
        turns = list
        // Every answer goes into his own bank on this phone, so he can revise it later.
        scope.launch { m.repo.draft("interview:${q.id}", text) }
        val next = if (list.size >= MockCoach.SIZE) null else MockCoach.next(role, text, asked + q.id, q.kind)
        if (next == null) finish(list) else {
            current = next
            asked = asked + q.id
            answer = ""
            answerStart = System.currentTimeMillis()
        }
    }

    when (step) {
        "session" -> {
            val q = current
            if (q == null) {
                LaunchedEffect(Unit) { step = "roles" }
                return
            }
            val elapsed = ((now - startedAt) / 1000).toInt().coerceAtLeast(0)
            Title(
                tr(s, "Mock interview", "مقابلة تجريبية"),
                tr(s, MOCK_ROLES.firstOrNull { it.id == role }?.en ?: "", MOCK_ROLES.firstOrNull { it.id == role }?.ar ?: ""),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr(s, "Question ${turns.size + 1} of ${MockCoach.SIZE}", "سؤال ${turns.size + 1} من ${MockCoach.SIZE}"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.qeTag("mock-progress"),
                )
                Text(clock(elapsed), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.qeTag("mock-timer"))
            }
            Panel(accent = true) {
                Text(
                    if (q.kind == "follow-up") tr(s, "Follow-up", "سؤال متابعة") else if (q.kind == "opening") tr(s, "Opening", "سؤال البداية") else tr(s, "Question", "سؤال"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.qeTag("mock-kind"),
                )
                Ltr { Text(q.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp, modifier = Modifier.qeTag("mock-question")) }
            }
            OutlinedTextField(
                answer,
                { answer = it },
                label = { Text(tr(s, "Your answer, out loud first then here", "إجابتك، قولها بصوت عالي الأول وبعدين اكتبها")) },
                minLines = 5,
                modifier = Modifier.fillMaxWidth().qeTag("mock-answer"),
            )
            if (voice.available) {
                OutlinedButton(
                    onClick = {
                        if (voice.listening) {
                            voice.stop()
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            voice.start { spoken -> answer = (if (answer.isBlank()) "" else answer.trimEnd() + " ") + spoken }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).qeTag("mock-voice"),
                ) {
                    Text(if (voice.listening) tr(s, "Stop and use what I said", "اقفل واستخدم اللي قلته") else tr(s, "Speak the answer", "اتكلم بالإجابة"))
                }
                if (voice.listening) Text(tr(s, "Listening. Speak English.", "بسمعك. اتكلم إنجليزي."), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                if (voice.error.isNotEmpty()) Text(voice.error, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = { submit() },
                enabled = answer.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).qeTag("mock-next"),
            ) {
                Text(
                    if (turns.size + 1 >= MockCoach.SIZE) tr(s, "Finish and see the report", "خلّص وشوف التقرير")
                    else tr(s, "Next question", "السؤال اللي بعده")
                )
            }
            Text(
                tr(
                    s,
                    "The follow-up questions come from what you say, the way an interviewer listens. The timer is the interview, not a test.",
                    "أسئلة المتابعة بتتولد من اللي بتقوله، زي ما المحاور بيسمع. التايمر هو المقابلة، مش امتحان.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        "report" -> {
            val session = report
            if (session == null) {
                LaunchedEffect(Unit) { step = "roles" }
                return
            }
            Title(tr(s, "Your report card", "تقرير المقابلة"), tr(s, MOCK_ROLES.firstOrNull { it.id == session.role }?.en ?: "", MOCK_ROLES.firstOrNull { it.id == session.role }?.ar ?: ""))
            Panel(accent = true) {
                Text(
                    tr(s, "${session.score} out of 100", "${session.score} من 100"),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.qeTag("mock-score"),
                )
                Text(tr(s, MockCoach.band(session.score), MockCoach.bandAr(session.score)), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("mock-band"))
                Text(
                    tr(
                        s,
                        "${session.turns.size} answers in ${clock(session.seconds)}. This is a practice estimate from what your answers covered, not a hiring prediction.",
                        "${session.turns.size} إجابة في ${clock(session.seconds)}. ده تقدير تدريبي من اللي إجاباتك غطته، مش توقع قرار توظيف.",
                    ),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Panel {
                Text(tr(s, "What you covered and missed", "اللي غطيته واللي فاتك"), fontWeight = FontWeight.SemiBold)
                session.turns.forEachIndexed { i, t ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.qeTag("mock-turn-$i")) {
                        Ltr { Text("${i + 1}. ${t.question}", fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 19.sp) }
                        Text(
                            tr(s, "${t.words} words · ${clock(t.seconds)} · ${t.covered.size} of ${t.points} covered", "${t.words} كلمة · ${clock(t.seconds)} · ${t.covered.size} من ${t.points}"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Ltr {
                            t.covered.forEach { Text("✓ $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                            t.missing.forEach { Text("✗ $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    if (i < session.turns.lastIndex) HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
            }
            Panel {
                Text(tr(s, "Three things to work on before the real one", "تلات حاجات تشتغل عليها قبل المقابلة الحقيقية"), fontWeight = FontWeight.SemiBold)
                MockCoach.topThree(session.turns).forEachIndexed { i, line ->
                    Text("${i + 1}. ${MockCoach.advice(line)}", fontSize = 13.sp, lineHeight = 20.sp, modifier = if (i == 0) Modifier.qeTag("mock-three") else Modifier)
                }
            }
            Panel {
                Text(tr(s, "The English", "الإنجليزي"), fontWeight = FontWeight.SemiBold)
                val phoneNotes = session.turns.flatMap { it.notes }.distinct()
                if (phoneNotes.isEmpty()) {
                    Text(tr(s, "No filler, no \"we\" where you meant \"I\", and a number in every answer.", "مفيش كلام حشو، ومفيش \"we\" مكان \"I\"، وفي رقم في كل إجابة."), fontSize = 12.sp)
                } else {
                    phoneNotes.forEach { Text("• $it", fontSize = 12.sp, lineHeight = 18.sp) }
                }
                Button(
                    onClick = {
                        aiState = "loading"
                        aiFix = null
                        val body =
                            session.turns.mapIndexed { i, t -> "Answer ${i + 1}: ${t.answer}" }.joinToString("\n\n")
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
                                                .put("context", JSONObject().put("source", "mock_interview").put("role", session.role)),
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
                    enabled = aiState != "loading",
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).qeTag("mock-ai"),
                ) { Text(tr(s, "Fix my English with the free AI", "صحّح إنجليزيتي بالذكاء الاصطناعي المجاني")) }
                when (aiState) {
                    "loading" -> Text(tr(s, "Reading your answers…", "بقرأ إجاباتك…"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.qeTag("mock-ai-loading"))
                    "failed" -> Text(
                        tr(s, "The AI correction is unavailable right now. The phone notes above still stand, and your answers are saved.", "تصحيح الذكاء الاصطناعي مش متاح دلوقتي. ملاحظات الموبايل فوق لسه شغالة، وإجاباتك محفوظة."),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.qeTag("mock-ai-failed"),
                    )
                    "ok" -> aiFix?.let { fix ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.qeTag("mock-ai-issues")) {
                            fix.issues.forEach { issue ->
                                Ltr { Text("${issue.original} → ${issue.corrected}", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                                if (issue.why.isNotEmpty()) Text(issue.why, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (fix.corrected.isNotEmpty()) {
                                Text(tr(s, "Your answers, corrected", "إجاباتك بعد التصحيح"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Ltr { Text(fix.corrected, fontSize = 13.sp) }
                            }
                        }
                    }
                }
            }
            Panel {
                Text(tr(s, "Your answers are in your bank", "إجاباتك في بنك إجاباتك"), fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("mock-saved"))
                Text(
                    tr(s, "Every answer from this session is saved on this phone. Revise them from Interview answers.", "كل إجابة من المقابلة محفوظة على الموبايل. راجعها من إجابات المقابلة."),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { start(session.role) }, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("mock-again")) {
                    Text(tr(s, "Again, same role", "تاني، نفس الوظيفة"))
                }
                OutlinedButton(onClick = { step = "roles" }, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("mock-back")) {
                    Text(tr(s, "Another role", "وظيفة تانية"))
                }
            }
        }
        else -> {
            Title(
                tr(s, "Mock interview", "مقابلة تجريبية"),
                tr(
                    s,
                    "A full session: six questions, follow-ups from your own answers, a running timer, and a report card at the end.",
                    "مقابلة كاملة: ست أسئلة، أسئلة متابعة من كلامك انت، تايمر شغال، وتقرير في الآخر.",
                ),
            )
            Panel {
                Text(tr(s, "How it works", "بتشتغل إزاي"), fontWeight = FontWeight.SemiBold)
                listOf(
                    tr(s, "Pick the role. Six questions, opening first.", "اختار الوظيفة. ست أسئلة، أولهم سؤال البداية."),
                    tr(s, "The follow-up reacts to what you said: name 8D and it asks which step you owned and what evidence you kept.", "سؤال المتابعة بيرد على اللي قلته: قول 8D فيسألك عن أنهي خطوة انت مسؤول عنها وإيه الدليل اللي حفظته."),
                    tr(s, "Answer by voice or by typing. The timer runs like a real interview.", "جاوب بالصوت أو بالكتابة. التايمر شغال زي المقابلة الحقيقية."),
                    tr(s, "At the end: a score, what you covered and missed, the English fixes, and three things to work on.", "في الآخر: درجة، اللي غطيته واللي فاتك، تصحيح الإنجليزي، وتلات حاجات تشتغل عليها."),
                    tr(s, "Everything stays on this phone. Only the English fix, when you press it, uses the app's free AI.", "كل حاجة بتفضل على الموبايل. بس تصحيح الإنجليزي لما تضغطه بيستخدم الذكاء الاصطناعي المجاني بتاع التطبيق."),
                ).forEach { Text("• $it", fontSize = 13.sp, lineHeight = 20.sp) }
            }
            Card(
                onClick = { spoken = true },
                modifier = Modifier.fillMaxWidth().qeTag("mock-spoken"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(tr(s, "Spoken interview · new", "مقابلة بالصوت · جديد"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        tr(
                            s,
                            "A phone call: it asks out loud, you answer out loud, it hears you and asks the next question by itself. Speed, fillers, pauses and the sentences to fix.",
                            "مكالمة: بيسأل بصوت عالي، بترد بصوتك، بيسمعك ويسأل اللي بعده لوحده. سرعتك، الحشو، الوقفات، والجمل اللي تصلحها.",
                        ),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    Text(tr(s, "Start the call", "ابدأ المكالمة"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
            MOCK_ROLES.forEach { r ->
                Card(
                    onClick = { start(r.id) },
                    modifier = Modifier.fillMaxWidth().qeTag("mock-role-${r.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(tr(s, r.en, r.ar), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(r.sub, fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(tr(s, "6 questions · report card", "٦ أسئلة · تقرير في الآخر"), fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (history.isNotEmpty()) {
                Panel {
                    Text(tr(s, "Your last sessions", "آخر مقابلاتك"), fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("mock-history"))
                    history.forEach { h ->
                        TextButton(onClick = { report = h; aiState = "idle"; aiFix = null; step = "report" }, modifier = Modifier.qeTag("mock-past-${h.id}")) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(
                                    tr(
                                        s,
                                        "${MOCK_ROLES.firstOrNull { it.id == h.role }?.en ?: h.role} · ${h.score}/100 · ${clock(h.seconds)}",
                                        "${MOCK_ROLES.firstOrNull { it.id == h.role }?.ar ?: h.role} · ${h.score}/100 · ${clock(h.seconds)}",
                                    ),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(tr(s, "Open the report", "افتح التقرير"), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                Text(tr(s, "Back to Practice", "رجوع للتدريب"))
            }
        }
    }
}
