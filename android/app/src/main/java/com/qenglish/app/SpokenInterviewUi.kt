package com.qenglish.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.qenglish.app.content.Question
import com.qenglish.app.content.QuestionBank
import com.qenglish.app.content.RubricPoint
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import org.json.JSONObject

private fun mmss(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return (if (m < 10) "0$m" else "$m") + ":" + (if (s < 10) "0$s" else "$s")
}

/** Arabic counts questions properly: one, two, three to ten, and more. */
private fun arAnswered(questions: Int): String =
    when {
        questions == 1 -> "أجبت على سؤال واحد"
        questions == 2 -> "أجبت على سؤالين"
        questions in 3..10 -> "أجبت على $questions أسئلة"
        else -> "أجبت على $questions سؤالاً"
    }

private fun oneDecimal(ms: Int): String {
    val tenths = (ms + 50) / 100
    return (tenths / 10).toString() + "." + (tenths % 10) + "s"
}

/**
 * The interviewer's voice: the same server voice the rest of the app uses, and the phone's own
 * voice when the server is not reachable or the phone has no account. If neither answers, the
 * call still moves on - a missing voice must never stall the session.
 */
/**
 * What to tell the learner when the interviewer's voice is not the server's.
 *
 * Two different things used to look the same: the free allowance being spent for the day, and the
 * server not answering. The first is expected and comes back tomorrow; the second is a fault. Both
 * are said in a sentence, and neither is a silent downgrade to a voice he did not choose.
 */
internal fun voiceNoticeFor(error: Exception): String =
    if (error is ApiFailure && error.code == 429)
        "The free server voice is used up for today. This interview uses the phone's voice; it comes back tomorrow."
    else "The server voice is not answering. This interview uses the phone's voice."

class SpokenVoice(
    private val context: Context,
    private val repo: Repository,
    private val scope: CoroutineScope,
) : InterviewVoice {
    private var job: Job? = null
    private var player: MediaPlayer? = null
    private var engine: TextToSpeech? = null
    private var ready = false
    private var generation = 0

    var speaking by mutableStateOf(false)
        private set
    var route by mutableStateOf("")
        private set

    /** What to tell the learner when the server voice is not the one speaking. Empty when it is. */
    var notice by mutableStateOf("")
        private set

    private fun engine(): TextToSpeech {
        val existing = engine
        if (existing != null) return existing
        val created = TextToSpeech(context) { ready = it == TextToSpeech.SUCCESS }
        engine = created
        return created
    }

    private suspend fun device(chunk: String) {
        val t = engine()
        if (!ready) withTimeoutOrNull(4000) { while (!ready) delay(50) }
        if (!ready) throw IllegalStateException("No device voice.")
        if (t.setLanguage(Locale.US) < 0) throw IllegalStateException("No English device voice.")
        t.voices
            ?.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
            ?.maxByOrNull { it.quality }
            ?.let { t.voice = it }
        t.setSpeechRate(0.97f)
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Unit> { cont ->
                t.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}

                        override fun onDone(id: String?) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        @Deprecated("platform")
                        override fun onError(id: String?) {
                            if (cont.isActive) cont.resumeWithException(IllegalStateException("Device voice failed."))
                        }
                    }
                )
                cont.invokeOnCancellation { t.stop() }
                if (t.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, "azverba-interview") == TextToSpeech.ERROR && cont.isActive)
                    cont.resumeWithException(IllegalStateException("Device voice unavailable."))
            }
        }
    }

    private suspend fun server(chunk: String) {
        val data = withTimeoutOrNull(12000) { withContext(Dispatchers.IO) { repo.synthesize(chunk) } }
            ?: throw java.io.IOException("Server voice timed out")
        val f = withContext(Dispatchers.IO) { File.createTempFile("interview-", ".wav", context.cacheDir).apply { writeBytes(data) } }
        var owned: MediaPlayer? = null
        try {
            withTimeout(60000) {
                suspendCancellableCoroutine<Unit> { cont ->
                    val p = MediaPlayer()
                    owned = p
                    player = p
                    p.setDataSource(f.absolutePath)
                    p.setOnPreparedListener { runCatching { it.start() }.onFailure { e -> if (cont.isActive) cont.resumeWithException(e) } }
                    p.setOnCompletionListener { if (cont.isActive) cont.resume(Unit) }
                    p.setOnErrorListener { _, _, _ ->
                        if (cont.isActive) cont.resumeWithException(java.io.IOException("Playback failed"))
                        true
                    }
                    cont.invokeOnCancellation { runCatching { p.stop() } }
                    p.prepareAsync()
                }
            }
        } finally {
            runCatching { owned?.release() }
            if (player === owned) player = null
            f.delete()
        }
    }

    override fun speak(text: String, onDone: () -> Unit) {
        stop()
        val mine = generation
        speaking = true
        job =
            scope.launch {
                // The server voice leads, as he asked: one consistent voice that is not the
                // phone's. Measured cost is 12 requests and about 54 seconds of audio for a whole
                // interview against 100 requests a day on the free allowance, so the server says
                // plainly when it is used up and the phone's voice takes the rest of that call.
                // Every call tries the server first again, so it comes back on its own when the
                // allowance resets - no setting, nothing for him to do.
                var useDevice = false
                try {
                    for (chunk in speechChunks(text)) {
                        if (generation != mine) return@launch
                        if (useDevice) {
                            device(chunk)
                            route = "device"
                        } else {
                            try {
                                server(chunk)
                                route = "server"
                                notice = ""
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                useDevice = true
                                notice = voiceNoticeFor(e)
                                device(chunk)
                                route = "device"
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // No voice at all: the question is on screen and the call continues.
                    route = "none"
                } finally {
                    if (generation == mine) {
                        speaking = false
                        onDone()
                    }
                }
            }
    }

    override fun stop() {
        generation++
        job?.cancel()
        job = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { engine?.stop() }
        speaking = false
    }

    fun destroy() {
        stop()
        runCatching { engine?.shutdown() }
        engine = null
    }
}

/**
 * The interviewer's ears: the phone's own speech recogniser, free and on the device, restarted
 * automatically so a long answer is not cut off when the recogniser ends an utterance on a pause.
 */
/**
 * When the phone's recogniser closes an utterance, the app listens again so he can keep talking.
 * It never does that forever: after [LIMIT] restarts it says so instead. The rule is a plain object
 * so it is tested without a phone, and the recogniser callback only asks it what to do.
 */
class RecogniserRestarts(private val limit: Int = LIMIT) {
    var used = 0
        private set

    /** True when another listen is allowed; false when it is time to tell him to tap the microphone. */
    fun again(): Boolean {
        if (used >= limit) return false
        used++
        return true
    }

    /** A busy or client error is the app's own doing, not a sign of a stuck recogniser. */
    fun forget() { used = 0 }

    fun reset() { used = 0 }

    companion object {
        const val LIMIT = 80
    }
}

class SpokenEars(private val context: Context) : InterviewEars {
    override val available: Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    private var recognizer: SpeechRecognizer? = null
    private var onText: ((String) -> Unit)? = null
    private var onProblem: ((String) -> Unit)? = null
    private var committed = ""
    private var segment = ""
    private var stopped = true
    private val restarts = RecogniserRestarts()

    private fun publish() {
        val whole = (committed + " " + segment).trim()
        onText?.invoke(whole)
    }

    private fun build(): SpeechRecognizer {
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {}

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {}

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    if (stopped) return
                    segment = ""
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        onProblem?.invoke("Microphone permission is off for Azverba.")
                        return
                    }
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) {
                        restarts.forget()
                        return
                    }
                    // Nothing heard yet, or the recogniser closed the utterance: listen again.
                    if (restarts.again()) restartSoon()
                    else onProblem?.invoke("The recogniser stopped. Tap the microphone to carry on.")
                }

                override fun onResults(results: android.os.Bundle?) {
                    if (stopped) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                    if (text.isNotEmpty()) {
                        committed = (committed + " " + text).trim()
                        segment = ""
                        publish()
                    }
                    if (!stopped && restarts.again()) restartSoon()
                }

                override fun onPartialResults(partialResults: android.os.Bundle?) {
                    if (stopped) return
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (text.isNotBlank() && text.trim() != segment.trim()) {
                        segment = text
                        publish()
                    }
                }

                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            }
        )
        return r
    }

    private fun restartSoon() {
        val r = recognizer ?: return
        runCatching {
            r.cancel()
            r.startListening(intent())
        }
    }

    private fun intent(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500)
        }

    override fun listen(onText: (String) -> Unit, onProblem: (String) -> Unit) {
        this.onText = onText
        this.onProblem = onProblem
        stopped = false
        restarts.reset()
        committed = ""
        segment = ""
        if (!available) {
            onProblem("This phone has no speech recogniser.")
            return
        }
        val r = build()
        runCatching { r.startListening(intent()) }.onFailure { onProblem("The recogniser did not start.") }
    }

    override fun stop() {
        stopped = true
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.cancel() }
        recognizer?.destroy()
        recognizer = null
        onText = null
        onProblem = null
    }
}

/**
 * The spoken interview, from the first ring to the fluency report.
 *
 * Nothing here needs an account: the questions are spoken by the phone (or the app's server voice
 * when it is reachable), the answers are heard by the phone's recogniser, and every fluency number
 * is computed on the phone. The AI polish on the report is the only optional network step.
 */
@Composable
fun SpokenInterview(
    m: AppModel,
    s: AppState,
    onExit: () -> Unit,
    voiceOverride: InterviewVoice? = null,
    earsOverride: InterviewEars? = null,
    clockOverride: (() -> Long)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The phone's own voice and recogniser unless the caller supplies others (the automated
    // screens do); nothing is read from a global.
    val voice = remember { voiceOverride ?: SpokenVoice(context, m.repo, scope) }
    val ears = remember { earsOverride ?: SpokenEars(context) }
    val clock = clockOverride ?: { android.os.SystemClock.elapsedRealtime() }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { voice.stop() }
            runCatching { ears.stop() }
            (voice as? SpokenVoice)?.destroy()
        }
    }

    var step by rememberSaveable { mutableStateOf("roles") }
    var role by rememberSaveable { mutableStateOf("iqc") }
    var state by remember { mutableStateOf(SpokenState()) }
    var session by remember { mutableStateOf<SpokenSession?>(null) }
    var history by remember { mutableStateOf<List<SpokenSession>>(emptyList()) }
    var replayQid by remember { mutableStateOf("") }
    var micProblem by remember { mutableStateOf("") }
    val engineRef = remember { mutableStateOf<SpokenInterviewEngine?>(null) }

    LaunchedEffect(Unit) { history = SpokenStore.load(m.repo) }

    fun beginCall(roleId: String, only: Question? = null, seed: List<SpokenTurn> = emptyList(), replay: String = "", sessionId: String = "", sessionAt: Long = 0L) {
        role = roleId
        replayQid = replay
        val engine =
            SpokenInterviewEngine(
                role = roleId,
                voice = voice,
                ears = ears,
                clock = clock,
                publish = { state = it },
                finish = { done ->
                    session = done
                    history = SpokenStore.add(history, done)
                    val encoded = SpokenStore.encode(history)
                    scope.launch {
                        m.repo.draft(SpokenStore.PATH, encoded)
                        done.turns.forEach { turn -> turn.last?.let { m.repo.draft("interview:${turn.qid}", it.transcript) } }
                    }
                    step = "report"
                },
                seedTurns = seed,
                onlyQuestion = only,
                sessionId = sessionId,
                sessionAt = sessionAt,
            )
        engineRef.value = engine
        state = SpokenState()
        step = "call"
        engine.start()
    }

    val mic =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) micProblem = "" else micProblem = "Microphone permission is off for Azverba."
        }

    fun startCall(roleId: String) {
        micProblem = ""
        // Only a call that will really use the microphone asks for it.
        val real = voiceOverride == null && earsOverride == null
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (real && !granted) {
            mic.launch(Manifest.permission.RECORD_AUDIO)
            micProblem = "Allow the microphone, then tap the role again to start the call."
            return
        }
        beginCall(roleId)
    }

    // The clock the call runs on is real time, not the frame clock: the session must keep moving
    // even when nothing on screen changes.
    LaunchedEffect(engineRef.value) {
        val engine = engineRef.value ?: return@LaunchedEffect
        withContext(Dispatchers.Default) {
            while (isActive && step == "call") {
                engine.tick()
                delay(150)
            }
        }
    }

    when (step) {
        "call" ->
            SpokenCallScreen(
                s = s,
                state = state,
                voiceNotice = (voice as? SpokenVoice)?.notice.orEmpty(),
                onAgain = { engineRef.value?.again() },
                onNext = { engineRef.value?.advance() },
                onEnd = { engineRef.value?.stop() },
            )
        "report" -> {
            val shown = session
            if (shown == null) {
                LaunchedEffect(Unit) { step = "roles" }
            } else {
                SpokenReport(
                    m = m,
                    s = s,
                    session = shown,
                    onAgainQuestion = { turn ->
                        beginCall(
                            roleId = shown.role,
                            only = QuestionBank.byId(turn.qid) ?: Question(turn.qid, shown.role, "story", turn.question, emptyList(), turn.kind),
                            seed = shown.turns,
                            replay = turn.qid,
                            sessionId = shown.id,
                            sessionAt = shown.at,
                        )
                    },
                    onNewSession = { step = "roles" },
                    onExit = onExit,
                )
            }
        }
        else -> SpokenRoles(
            s = s,
            history = history,
            micProblem = micProblem,
            onStart = { startCall(it) },
            onOpen = { session = it; step = "report" },
            onExit = onExit,
        )
    }
}

@Composable
private fun SpokenRoles(
    s: AppState,
    history: List<SpokenSession>,
    micProblem: String,
    onStart: (String) -> Unit,
    onOpen: (SpokenSession) -> Unit,
    onExit: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title(
            tr(s, "Spoken interview", "مقابلة بالصوت"),
            tr(
                s,
                "A fifteen-minute interview on one role. It asks out loud, you answer out loud, and the next question goes back to whatever you left thin. At the end: the specific weaknesses with your own words as evidence, and a two-week plan.",
                "مقابلة ١٥ دقيقة على وظيفة واحدة. بيسألك بصوت عالي، بترد بصوتك، والسؤال اللي بعده بيرجع للحاجة اللي سبتها ناقصة. وفي الآخر: نقاط ضعفك بأدلة من كلامك، وخطة أسبوعين.",
            ),
        )
        Panel(accent = true) {
            Text(tr(s, "How the call works", "المكالمة بتمشي إزاي"), fontWeight = FontWeight.SemiBold)
            listOf(
                tr(s, "Pick the role. The app speaks the opening question.", "اختار الوظيفة. البرنامج يقول سؤال البداية بصوت عالي."),
                tr(s, "Speak your answer. It hears you and moves on by itself when you stop talking.", "اتكلم بالإجابة. بيسمعك وبينتقل لوحده أول ما تسكت."),
                tr(s, "Say it again as many times as you want: every attempt is kept and compared.", "قولها تاني كام مرة ما تحب: كل محاولة محفوظة ومقارنة باللي قبلها."),
                tr(s, "At the end: speed, filler sounds, where you stopped, and the sentences to say better.", "في الآخر: سرعتك، كلام الحشو، فين وقفت، والجمل اللي تقولها أحسن."),
                tr(s, "All of it runs on this phone, with or without an account.", "كله بيشتغل على الموبايل، بحساب أو من غيره."),
            ).forEach { Text("• $it", fontSize = 13.sp, lineHeight = 20.sp) }
        }
        if (micProblem.isNotEmpty())
            Text(micProblem, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.qeTag("spoken-mic-problem"))
        listOf("iqc", "sqe", "qm", "gulf").forEach { id ->
            val label = InterviewPool.roleLabel(id)
            Card(
                onClick = { onStart(id) },
                modifier = Modifier.fillMaxWidth().qeTag("spoken-start-$id"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(tr(s, label.first, label.second), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(InterviewPool.roleSub(id), fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(tr(s, "Start the call · 15 minutes · weakness report and a two-week plan", "ابدأ المكالمة · ١٥ دقيقة · تقرير نقاط الضعف وخطة أسبوعين"), fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (history.isNotEmpty()) {
            Panel {
                Text(tr(s, "Your last spoken sessions", "آخر مقابلاتك بالصوت"), fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("spoken-history"))
                history.forEach { h ->
                    TextButton(onClick = { onOpen(h) }, modifier = Modifier.qeTag("spoken-past-${h.id}")) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                tr(
                                    s,
                                    "${MOCK_ROLES.firstOrNull { it.id == h.role }?.en ?: h.role} · ${h.score}/100 · ${mmss(h.seconds)}",
                                    "${MOCK_ROLES.firstOrNull { it.id == h.role }?.ar ?: h.role} · ${h.score}/100 · ${mmss(h.seconds)}",
                                ),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                tr(s, "${h.answers} answers · ${h.wpm} wpm · open the report", "${h.answers} إجابة · ${h.wpm} كلمة/دقيقة · افتح التقرير"),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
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

@Composable
private fun SpokenCallScreen(
    s: AppState,
    state: SpokenState,
    voiceNotice: String = "",
    onAgain: () -> Unit,
    onNext: () -> Unit,
    onEnd: () -> Unit,
) {
    val q = state.question
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr(s, "Question ${state.turnIndex}", "سؤال ${state.turnIndex}"),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.qeTag("spoken-counter"),
            )
            Text(
                tr(s, "${mmss((state.remainingMs / 1000).toInt())} left", "فاضل ${mmss((state.remainingMs / 1000).toInt())}"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.qeTag("spoken-timer"),
            )
        }
        Panel(accent = true) {
            val label =
                when (state.phase) {
                    "asking" -> tr(s, "The interviewer is speaking…", "المحاور بيتكلم…")
                    "listening" -> if (state.live.isEmpty()) tr(s, "Listening. Speak when you are ready.", "بسمعك. اتكلم لما تكون جاهز.") else tr(s, "Listening…", "بسمعك…")
                    "scored" -> tr(s, "Answer heard. Next question in a moment.", "وصلت الإجابة. السؤال اللي بعده بعد لحظة.")
                    else -> tr(s, "Ready", "جاهز")
                }
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.qeTag("spoken-state"),
            )
            Ltr { Text(q?.text ?: "", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp, modifier = Modifier.qeTag("spoken-question")) }
            // What a good answer is made of, in one line: the rubric points for this question, plus
            // the shape. A learner who knows what to say is not stuck on what to answer.
            val shape = q?.points?.take(3)?.joinToString("; ") { it.label }.orEmpty()
            if (shape.isNotEmpty())
                Text(
                    tr(
                        s,
                        "A good answer covers: $shape. Two or three sentences: what you found, what you did, what changed.",
                        "الإجابة الكويسة بتغطي: $shape. جملتين تلاتة: لقيت إيه، عملت إيه، وإيه اللي اتغير.",
                    ),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.qeTag("spoken-shape"),
                )
            if (state.reason.isNotEmpty())
                Text(
                    tr(s, state.reason, state.reasonAr),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.qeTag("spoken-reason"),
                )
            if (state.attemptIndex > 1)
                Text(
                    tr(s, "Attempt ${state.attemptIndex} on this question", "المحاولة ${state.attemptIndex} على السؤال ده"),
                    fontSize = 12.sp,
                    modifier = Modifier.qeTag("spoken-attempt"),
                )
        }
        // The microphone is what this screen depends on, so its permission is read here and the
        // screen says plainly when it is missing, rather than showing an empty box.
        val context = LocalContext.current
        val micGranted =
            remember {
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            }
        // When the server voice is not the one speaking, say why. A downgrade nobody mentions is
        // how he ended up listening to a voice he had already rejected.
        if (voiceNotice.isNotEmpty())
            Text(
                voiceNotice,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.qeTag("spoken-voice-notice"),
            )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Speaking is the primary thing on this screen, and speaking is not a button: the
                // call is already listening. So the block says so in plain words, and says plainly
                // when the microphone is not reaching the app at all, instead of a bare ellipsis.
                Text(
                    tr(s, "Speak now. Say your answer out loud.", "اتكلم دلوقتي. قول إجابتك بصوت عالي."),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 24.sp,
                    modifier = Modifier.qeTag("spoken-speak"),
                )
                Text(
                    tr(s, "The call is listening already. You do not need to press anything.", "المكالمة بتسمعك خلاص. مش محتاج تدوس على حاجة."),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(tr(s, "What the phone hears", "اللي الموبايل بيسمعه"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    state.live.ifEmpty {
                        tr(
                            s,
                            "Waiting to hear you… speak normally and your words appear here. If nothing appears, the microphone is not reaching the app.",
                            "مستني أسمعك… اتكلم عادي وكلامك هيظهر هنا. لو مفيش حاجة ظهرت، يبقى الميكروفون مش واصل للتطبيق.",
                        )
                    },
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color =
                        if (state.live.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.heightIn(min = 90.dp).fillMaxWidth().qeTag("spoken-live"),
                )
                if (state.message.isNotEmpty())
                    Text(state.message, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.qeTag("spoken-message"))
                if (!micGranted)
                    Text(
                        tr(
                            s,
                            "Microphone permission is off for Azverba. Allow it in the phone's settings; until then the app cannot hear you.",
                            "إذن الميكروفون مقفول لـ Azverba. افتحه من إعدادات الموبايل؛ لحد ساعتها التطبيق مش هيقدر يسمعك.",
                        ),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.qeTag("spoken-mic-permission"),
                    )
            }
        }
        state.last?.let { a ->
            Panel {
                Text(tr(s, "Last answer", "آخر إجابة"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(
                    tr(
                        s,
                        "${a.words} words in ${a.seconds}s · ${a.wpm} wpm · ${a.fillerTotal} fillers · longest stop ${oneDecimal(a.longestPauseMs)}",
                        "${a.words} كلمة في ${a.seconds} ثانية · ${a.wpm} كلمة/دقيقة · ${a.fillerTotal} حشو · أطول وقفة ${oneDecimal(a.longestPauseMs)}",
                    ),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.qeTag("spoken-last"),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onAgain, modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("spoken-again")) {
                Text(tr(s, "Say it again", "قولها تاني"))
            }
            Button(onClick = onNext, modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("spoken-next")) {
                Text(tr(s, "Next question", "السؤال اللي بعده"))
            }
        }
        TextButton(onClick = onEnd, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).qeTag("spoken-end")) {
            Text(tr(s, "End the call and see the report", "اقفل المكالمة وشوف التقرير"))
        }
        Text(
            tr(
                s,
                "The questions come out loud and your answers are heard on this phone. The next question goes back to whatever you left thin, the way an interviewer circles back.",
                "الأسئلة بتتقال بصوت عالي وإجاباتك بتتسمع على الموبايل. السؤال اللي بعده بيرجع للحاجة اللي سبتها ناقصة، زي ما المحاور بيرجع يسأل تاني.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SpokenReport(
    m: AppModel,
    s: AppState,
    session: SpokenSession,
    onAgainQuestion: (SpokenTurn) -> Unit,
    onNewSession: () -> Unit,
    onExit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var aiState by remember { mutableStateOf("idle") }
    var grade by remember { mutableStateOf<InterviewGrade?>(null) }
    // Why the last attempt did not come back, so the sentence he reads is about his actual situation
    // and not one generic "unavailable" for a spent allowance, a refusal and a garbled answer alike.
    var aiTrouble by remember { mutableStateOf(GradeTrouble.UNKNOWN) }
    // One interview makes at most two AI requests, however many times the panel is tapped.
    val budget = remember(session.id) { SessionAiBudget() }
    val role = InterviewPool.roleLabel(session.role)
    val weaknesses = remember(session.id) { WeaknessReport.analyse(session.turns) }
    var plan by remember(session.id) { mutableStateOf<TwoWeekPlan?>(null) }
    LaunchedEffect(session.id) {
        val stored = PlanStore.load(m.repo)
        val fresh =
            if (stored != null && stored.at == session.at && stored.role == session.role) stored
            else PlanBuilder.build(session.role, session.turns, weaknesses, session.at).also { built ->
                m.repo.draft(PlanStore.PATH, PlanStore.encode(built))
            }
        plan = fresh
    }

    // The app shell already scrolls the page; a second scroll here would collapse to nothing.
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Title(tr(s, "Fluency report", "تقرير الطلاقة"), tr(s, role.first, role.second))
        Panel(accent = true) {
            Text(
                tr(s, "${session.score} out of 100", "${session.score} من 100"),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.qeTag("spoken-score"),
            )
            Text(tr(s, Fluency.band(session.score), Fluency.bandAr(session.score)), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("spoken-band"))
            Text(
                tr(
                    s,
                    "You answered ${session.turns.size} ${if (session.turns.size == 1) "question" else "questions"}" +
                        (if (session.answers > session.turns.size) " in ${session.answers} attempts" else "") +
                        " in ${mmss(session.seconds)}. Measured on this phone from your own voice.",
                    "${arAnswered(session.turns.size)}" +
                        (if (session.answers > session.turns.size) " في ${session.answers} محاولة" else "") +
                        " في ${mmss(session.seconds)}. متقاس على الموبايل من صوتك.",
                ),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Panel(accent = true) {
            Text(tr(s, "Where you are weak", "فين نقط ضعفك"), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (weaknesses.isEmpty()) {
                Text(
                    tr(s, "Nothing stood out this time: numbers in the answers, the right length, no filler, and the rubric covered.", "مفيش حاجة باينة المرة دي: أرقام في الإجابات، الطول مناسب، مفيش حشو، والنقاط متغطية."),
                    fontSize = 12.sp,
                )
            } else {
                weaknesses.forEachIndexed { i, w ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.qeTag("spoken-weakness-$i")) {
                        Text(
                            tr(s, "${w.count}× ${w.label}", "${w.count}× ${w.labelAr}"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 19.sp,
                        )
                        if (w.evidence.isNotEmpty())
                            Ltr { Text("\u201C${w.evidence}\u201D", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 17.sp) }
                    }
                }
            }
        }
        Panel {
            Text(tr(s, "Your two-week plan", "خطتك لأسبوعين"), fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("spoken-plan"))
            Text(
                tr(s, "Built from what this interview found. Tick each day as you do it; it is saved on this phone.", "مبنية على اللي المقابلة دي لاقته. علّم على كل يوم تعمله؛ محفوظة على الموبايل."),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            plan?.days?.forEach { day ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().qeTag("spoken-plan-day-${day.day}")) {
                    Checkbox(
                        checked = day.done,
                        onCheckedChange = { checked ->
                            val current = plan ?: return@Checkbox
                            val next = PlanStore.tick(current, day.day, checked)
                            plan = next
                            scope.launch { m.repo.draft(PlanStore.PATH, PlanStore.encode(next)) }
                        },
                        modifier = Modifier.qeTag("spoken-plan-tick-${day.day}"),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            tr(s, "Day ${day.day} · ${day.focus}", "يوم ${day.day} · ${day.focusAr}"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Ltr {
                            Text(
                                day.questions.joinToString(" · ") { qid ->
                                    InterviewPool.byId(session.role, qid)?.text?.take(70) ?: qid
                                },
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp,
                            )
                        }
                        Text(day.drill, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, lineHeight = 16.sp)
                    }
                }
            }
        }
        Panel {
            Text(tr(s, "How you spoke", "إنت اتكلمت إزاي"), fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric(tr(s, "Speed", "السرعة"), "${session.wpm}", tr(s, "words/min", "كلمة/دقيقة"), "spoken-wpm")
                Metric(tr(s, "Fillers", "الحشو"), "${session.fillerTotal}", tr(s, "sounds", "مرة"), "spoken-fillers")
                Metric(tr(s, "Longest stop", "أطول وقفة"), oneDecimal(session.longestPauseMs), tr(s, "silence", "سكوت"), "spoken-pauses")
            }
            val fillers = session.turns.flatMap { it.last?.fillers?.keys ?: emptySet() }.distinct()
            Text(
                if (fillers.isEmpty()) tr(s, "No filler sounds at all. That is the hardest part and you did it.", "مفيش كلام حشو خالص. ده أصعب حاجة وانت عملتها.")
                else tr(s, "The filler sounds you used: ${fillers.joinToString(", ")}.", "كلام الحشو اللي قلته: ${fillers.joinToString(", ")}."),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.qeTag("spoken-filler-list"),
            )
            // One bullet per distinct stop, in the order he made them, even when he said the same
            // question twice and the same stop shows up in both attempts.
            val pauses =
                session.turns
                    .flatMap { t -> (t.last?.pauses ?: emptyList()).map { t to it } }
                    .filter { it.second.ms >= Fluency.LONG_PAUSE_MS }
                    .distinctBy { it.second.beforeWord.lowercase() to it.second.afterWord.lowercase() }
            if (pauses.isNotEmpty()) {
                Text(tr(s, "Where you stopped:", "فين وقفت:"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                pauses.take(3).forEach { (turn, pause) ->
                    Text(
                        tr(
                            s,
                            "• after \"${pause.beforeWord}\" for ${oneDecimal(pause.ms)} before \"${pause.afterWord}\"",
                            "• بعد \"${pause.beforeWord}\" لمدة ${oneDecimal(pause.ms)} قبل \"${pause.afterWord}\"",
                        ),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
        Panel {
            Text(tr(s, "Question by question", "سؤال بسؤال"), fontWeight = FontWeight.SemiBold)
            session.turns.forEachIndexed { i, turn ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.qeTag("spoken-turn-$i")) {
                    Ltr { Text("${i + 1}. ${turn.question}", fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 19.sp) }
                    turn.attempts.forEachIndexed { n, a ->
                        Text(
                            tr(
                                s,
                                "Attempt ${n + 1}: ${a.words} words · ${a.wpm} wpm · ${a.fillerTotal} fillers · ${a.clean}/100 delivery · ${a.covered.size}/${a.points} covered",
                                "المحاولة ${n + 1}: ${a.words} كلمة · ${a.wpm} كلمة/دقيقة · ${a.fillerTotal} حشو · ${a.clean}/100 إلقاء · ${a.covered.size}/${a.points} متغطي",
                            ),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.qeTag("spoken-attempt-$i-$n"),
                        )
                    }
                    if (turn.attempts.size > 1) {
                        val first = turn.attempts.first()
                        val last = turn.attempts.last()
                        val dw = last.wpm - first.wpm
                        val df = last.fillerTotal - first.fillerTotal
                        val dp = last.longestPauseMs - first.longestPauseMs
                        Text(
                            tr(
                                s,
                                "First to last: ${if (dw >= 0) "+" else ""}$dw wpm, ${if (df <= 0) "" else "+"}$df fillers, ${if (dp >= 0) "+" else ""}${oneDecimal(dp)} longest stop, ${if (last.score >= first.score) "+" else ""}${last.score - first.score} points.",
                                "من الأول للآخر: ${if (dw >= 0) "+" else ""}$dw كلمة/دقيقة، ${if (df <= 0) "" else "+"}$df حشو، ${if (dp >= 0) "+" else ""}${oneDecimal(dp)} أطول وقفة، ${if (last.score >= first.score) "+" else ""}${last.score - first.score} درجة.",
                            ),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.qeTag("spoken-delta-$i"),
                        )
                    } else {
                        Text(
                            tr(s, "Say this one again to see the change.", "قول السؤال ده تاني عشان تشوف الفرق."),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val fixes = SentenceFixer.worst(turn.last?.transcript.orEmpty(), 2)
                    fixes.forEachIndexed { k, f ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.qeTag("spoken-fix-$i-$k")) {
                            Ltr { Text("✗ ${f.original}", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                            Ltr { Text("✓ ${f.better}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                            if (f.why.isNotEmpty()) Text(f.why, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    OutlinedButton(
                        onClick = { onAgainQuestion(turn) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).qeTag("spoken-replay-$i"),
                    ) { Text(tr(s, "Run this question again", "اعمل السؤال ده تاني")) }
                }
                if (i < session.turns.lastIndex) HorizontalDivider(Modifier.padding(vertical = 6.dp))
            }
        }
        Panel {
            Text(tr(s, "Three things before the real interview", "تلات حاجات قبل المقابلة الحقيقية"), fontWeight = FontWeight.SemiBold)
            val lines =
                MockCoach.topThree(
                    session.turns.mapNotNull { it.last }.map { a ->
                        MockTurn("", "", a.transcript, a.points, a.covered, a.missing, a.notes, a.words, a.seconds)
                    }
                )
            lines.forEachIndexed { i, line ->
                Text("${i + 1}. ${MockCoach.advice(line)}", fontSize = 13.sp, lineHeight = 20.sp, modifier = if (i == 0) Modifier.qeTag("spoken-three") else Modifier)
            }
        }
        Panel {
            Text(tr(s, "The written English, with the free AI", "الإنجليزي المكتوب، بالذكاء الاصطناعي المجاني"), fontWeight = FontWeight.SemiBold)
            Text(
                tr(s, "Optional. It needs a connection and an account. The report above is complete without it.", "اختياري. محتاج نت وحساب. التقرير فوق كامل من غيره."),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    if (!budget.mayAsk()) {
                        aiState = "spent"
                        return@Button
                    }
                    aiState = "loading"
                    grade = null
                    // The whole interview in one request: every answer he gave, sent once.
                    val turns =
                        org.json.JSONArray().apply {
                            session.turns.forEach { turn ->
                                put(
                                    JSONObject()
                                        .put("qid", turn.qid)
                                        .put("question", turn.question)
                                        .put("answer", turn.last?.transcript.orEmpty()),
                                )
                            }
                        }
                    scope.launch {
                        try {
                            val raw =
                                JSONObject(
                                    m.repo.post(
                                        "interview/grade",
                                        JSONObject().put("role", session.role).put("turns", turns),
                                    ),
                                )
                            val read = InterviewGradeReader.read(raw)
                            // The request is only counted once the server has graded something: a
                            // failure, or a reply with nothing usable in it, has not spent a request.
                            if (read != null && read.gradedCount > 0) {
                                budget.charge()
                                grade = read
                                aiState = "ok"
                            } else {
                                grade = null
                                aiState = "failed"
                            }
                        } catch (e: Exception) {
                            grade = null
                            aiTrouble =
                                if (e is ApiFailure) GradeTroubleReader.read(e.code, e.body)
                                else GradeTrouble.UNKNOWN
                            aiState = "failed"
                        }
                    }
                },
                enabled = aiState != "loading" && budget.mayAsk() &&
                    (aiState != "failed" || aiTrouble.canRetry),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).qeTag("spoken-ai"),
            ) { Text(tr(s, "Polish the English with the free AI", "ظبّط الإنجليزي بالذكاء الاصطناعي المجاني")) }
            when (aiState) {
                "loading" -> Text(tr(s, "Reading your answers…", "بقرأ إجاباتك…"), fontSize = 12.sp, modifier = Modifier.qeTag("spoken-ai-loading"))
                "failed" -> Text(
                    tr(s, GradeTroubleCopy.of(aiTrouble).en, GradeTroubleCopy.of(aiTrouble).ar),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.qeTag("spoken-ai-failed"),
                )
                "spent" -> Text(
                    tr(s, "This session has used its two AI requests. Everything above still stands.", "الجلسة دي استخدمت طلبات الذكاء الاصطناعي الاتنين. كل اللي فوق لسه شغال."),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.qeTag("spoken-ai-spent"),
                )
                "ok" -> grade?.let { g ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.qeTag("spoken-ai-grade")) {
                        if (g.summary.isNotEmpty()) {
                            Text(tr(s, "Across the whole interview", "على مستوى المقابلة كلها"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(g.summary, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                        if (g.partial) {
                            Text(
                                tr(
                                    s,
                                    "${g.gradedCount} of ${g.turns.size} answers were graded. The rest came back without a grade, which says nothing about them; tap again if you want the rest.",
                                    "${g.gradedCount} من ${g.turns.size} إجابة اتقيّمت. الباقي رجع من غير تقييم، وده مش حكم عليه؛ دوس تاني لو عايز الباقي.",
                                ),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.qeTag("spoken-ai-partial"),
                            )
                        }
                        session.turns.forEachIndexed { i, turn ->
                            val t = g.forQid(turn.qid) ?: return@forEachIndexed
                            if (t.fixes.isEmpty() && t.note.isEmpty()) return@forEachIndexed
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(tr(s, "Answer ${i + 1}", "إجابة ${i + 1}"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                t.fixes.forEach { fix ->
                                    Ltr { Text("${fix.original} → ${fix.corrected}", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                                    if (fix.why.isNotEmpty()) Text(fix.why, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (t.note.isNotEmpty()) Text(t.note, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        Panel {
            Text(tr(s, "Your answers are in your bank", "إجاباتك في بنك إجاباتك"), fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("spoken-saved"))
            Text(
                tr(s, "Every answer you spoke is saved on this phone. Revise them from Interview answers.", "كل إجابة قلتها محفوظة على الموبايل. راجعها من إجابات المقابلة."),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onNewSession, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("spoken-new")) {
                Text(tr(s, "New call", "مكالمة جديدة"))
            }
            OutlinedButton(onClick = onExit, modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("spoken-exit")) {
                Text(tr(s, "Back to Practice", "رجوع للتدريب"))
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, unit: String, tag: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, modifier = Modifier.qeTag(tag))
        Text(unit, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
