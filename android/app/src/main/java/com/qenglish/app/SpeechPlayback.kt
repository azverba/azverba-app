package com.qenglish.app

import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*

fun speechChunks(text: String): List<String> {
    val parts = mutableListOf<String>()
    var rest = text.trim()
    while (rest.length > 200) {
        var end = rest.lastIndexOf(' ', 200)
        if (end < 1) end = 200
        parts.add(rest.substring(0, end))
        rest = rest.substring(end).trim()
    }
    if (rest.isNotEmpty()) parts.add(rest)
    return parts
}

@Composable
fun SpeakButton(text: String, s: AppState, repo: Repository, deviceOnly: Boolean = false, onStart: () -> Unit = {}) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(false) }
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    var slow by rememberSaveable { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    fun stop() {
        generation++
        job?.cancel()
        job = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        engine?.stop()
        playing = false
    }
    DisposableEffect(Unit) {
        val t = TextToSpeech(c) { ready = it == TextToSpeech.SUCCESS }
        engine = t
        onDispose {
            job?.cancel()
            runCatching { player?.release() }
            t.stop()
            t.shutdown()
        }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) stop()
            }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    suspend fun local(chunk: String) {
        val t = engine ?: throw Exception("No device voice installed.")
        if (!ready || t.setLanguage(Locale.US) < 0)
            throw Exception(
                "Install an English Text-to-Speech voice in Android settings, or read the transcript."
            )
        val localVoice = t.voices
            ?.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
            ?.maxByOrNull { it.quality }
        if(deviceOnly && localVoice == null) throw Exception("Install an offline English device voice, or read the transcript.")
        localVoice?.let { t.voice = it }
        t.setSpeechRate(if (slow) .75f else .95f)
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
                            if (cont.isActive)
                                cont.resumeWithException(
                                    Exception("Device voice failed. Read the transcript.")
                                )
                        }
                    }
                )
                cont.invokeOnCancellation { t.stop() }
                if (
                    t.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, "qenglish") ==
                        TextToSpeech.ERROR && cont.isActive
                )
                    cont.resumeWithException(Exception("Device voice unavailable."))
            }
        }
    }
    suspend fun remote(chunk: String, budgetMs: Long = 15_000) {
        // The backend sleeps on the free tier and takes tens of seconds to answer its first
        // request; a 12 s budget called that "unavailable" and degraded the whole session.
        val data =
            withTimeoutOrNull(budgetMs) { withContext(Dispatchers.IO) { repo.synthesize(chunk) } }
                ?: throw java.io.IOException("Server voice timed out")
        val f =
            withContext(Dispatchers.IO) {
                File.createTempFile("tts-", ".wav", c.cacheDir).apply { writeBytes(data) }
            }
        var ownedPlayer: MediaPlayer? = null
        try {
            withTimeout(60000) {
                suspendCancellableCoroutine<Unit> { cont ->
                    val p = MediaPlayer()
                    ownedPlayer = p
                    player = p
                    p.setDataSource(f.absolutePath)
                    p.setOnPreparedListener {
                        if (slow)
                            runCatching { it.playbackParams = it.playbackParams.setSpeed(.8f) }
                        runCatching { it.start() }
                            .onFailure { if (cont.isActive) cont.resumeWithException(it) }
                    }
                    p.setOnCompletionListener { if (cont.isActive) cont.resume(Unit) }
                    p.setOnErrorListener { _, _, _ ->
                        if (cont.isActive)
                            cont.resumeWithException(Exception("Audio playback unavailable"))
                        true
                    }
                    cont.invokeOnCancellation { runCatching { p.stop() } }
                    p.prepareAsync()
                }
            }
        } finally {
            runCatching { ownedPlayer?.release() }
            if (player === ownedPlayer) player = null
            f.delete()
        }
    }
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    if (playing) stop()
                    else {
                        onStart()
                        generation++
                        val mine = generation
                        playing = true
                        // Server voice first, as before: one consistent voice that is not
                        // dependent on the device. The device voice is only the fallback,
                        // and once playback falls back it stays on the device for the rest
                        // of this playback instead of switching voice mid-way.
                        notice =
                            if (deviceOnly) tr(s, "Loading device voice…", "جارٍ تحميل صوت الجهاز")
                            else tr(s, "Loading server voice…", "جارٍ تحميل صوت السيرفر…")
                        job =
                            scope.launch {
                                try {
                                    // One failed request no longer degrades the whole playback: the
                                    // server voice is tried again on the next chunk, and only two
                                    // failures in a row hand the rest of this playback to the phone.
                                    var serverFails = 0
                                    var first = true
                                    for (chunk in speechChunks(text)) {
                                        ensureActive()
                                        if (deviceOnly || serverFails >= 2) {
                                            notice =
                                                if (deviceOnly) tr(s, "Device voice only · no server call", "صوت الجهاز فقط · بدون طلب للسيرفر")
                                                else tr(s, "The server voice is not answering. This is the phone's voice.", "صوت السيرفر مش بيرد. ده صوت الموبايل.")
                                            withTimeout(60000) { local(chunk) }
                                        } else {
                                            try {
                                                remote(chunk, if (first) 45_000 else 15_000)
                                                notice = "Server voice · Orpheus"
                                                serverFails = 0
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                serverFails++
                                                notice = tr(
                                                    s,
                                                    "The server voice is not answering. Playing the phone's voice and trying the server again.",
                                                    "صوت السيرفر مش بيرد. بنشغّل صوت الموبايل وبنحاول السيرفر تاني.",
                                                )
                                                withTimeout(60000) { local(chunk) }
                                            }
                                        }
                                        first = false
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    notice = e.message ?: "Voice unavailable. Read the transcript."
                                } finally {
                                    if (generation == mine) playing = false
                                }
                            }
                    }
                }
            ) {
                Text(if (playing) tr(s, "Stop", "إيقاف") else tr(s, "Listen", "استمع"))
            }
            FilterChip(
                slow,
                { slow = !slow },
                enabled = !playing,
                label = { Text(tr(s, "Slow", "ببطء")) },
            )
        }
        if (notice.isNotEmpty()) Text(notice, fontSize = 12.sp)
    }
}
