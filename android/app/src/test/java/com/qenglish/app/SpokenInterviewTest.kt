package com.qenglish.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/** The interviewer's voice, faked: it records what it was asked to say and finishes on demand. */
class FakeVoice : InterviewVoice {
    val spoken = java.util.concurrent.CopyOnWriteArrayList<String>()

    @Volatile var pending: (() -> Unit)? = null

    override fun speak(text: String, onDone: () -> Unit) {
        spoken.add(text)
        pending = onDone
    }

    fun finishSpeaking() {
        val next = pending
        pending = null
        next?.invoke()
    }

    override fun stop() {
        pending = null
    }
}

/** His mouth, faked: the test decides what the phone heard and when. */
class FakeEars : InterviewEars {
    override val available = true

    @Volatile private var onText: ((String) -> Unit)? = null
    @Volatile private var onProblem: ((String) -> Unit)? = null

    @Volatile var listening = false
        private set

    @Volatile var starts = 0
        private set

    override fun listen(onText: (String) -> Unit, onProblem: (String) -> Unit) {
        this.onText = onText
        this.onProblem = onProblem
        listening = true
        starts++
    }

    fun say(text: String) {
        onText?.invoke(text)
    }

    fun problem(message: String) {
        onProblem?.invoke(message)
    }

    override fun stop() {
        listening = false
    }
}

/** The clock the test moves and the call reads from its own thread. */
class Ticker(start: Long) {
    @Volatile var now: Long = start
}

/**
 * The spoken interview on the real screens: the app asks out loud, he answers out loud, the phone
 * hears him, and the report carries the numbers the call measured. Everything is driven through the
 * same engine the phone runs; only the microphone, the voice and the clock are faked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpokenInterviewTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repo: Repository
    private lateinit var tickClock: Ticker

    private val answer =
        "In lot LN-2412 we found 3 covers with a 12 mm scratch against the 5 mm limit in WI-QA-01. " +
            "I put the lot on hold the same day and wrote the NCR. I owned the containment step of the 8D: " +
            "we sorted 840 pieces on the line and in the warehouse and I kept the photos as evidence. " +
            "After the fixture change the next three lots came in clean, so I closed it with the supplier."

    private fun shot(name: String) {
        val v = compose.activity.window.decorView
        val im = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { v.draw(Canvas(im)) }
        val f = File("build/screenshots-spoken/$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { im.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun text(tag: String): String =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }

    private fun idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    /**
     * Move the call's own clock forward. The screen ticks the engine on its own timer, so this only
     * advances the time the engine reads.
     */
    private fun tick(times: Int = 10, stepMs: Long = 300) {
        repeat(times) {
            tickClock.now += stepMs
            Thread.sleep(40)
            compose.waitForIdle()
        }
        compose.waitForIdle()
    }

    private fun waitFor(tag: String, timeout: Long = 20_000) {
        compose.waitUntil(timeout) {
            idle()
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @After fun tearDown() { if (::server.isInitialized) server.shutdown() }

    private fun mount(ar: Boolean = false, voice: FakeVoice, ears: FakeEars, start: Long) {
        tickClock = Ticker(start)
        runBlocking { context.store.edit { it.clear() } }
        context.getSharedPreferences("qenglish-welcome", Context.MODE_PRIVATE).edit().clear().commit()
        val f = JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val x = f.getJSONObject("get").optJSONObject(request.requestUrl!!.encodedPath)
                return if (x == null) MockResponse().setResponseCode(503)
                else MockResponse().setResponseCode(x.getInt("status")).setHeader("Content-Type", "application/json").setBody(x.get("body").toString())
            }
        }
        server.start()
        val r = Repository(context).also { runBlocking { it.saveSetting("language", if (ar) "ar" else "en") } }
        repo = r
        val wire = Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
        fun set(k: String, v: Any) { Repository::class.java.getDeclaredField(k).apply { isAccessible = true }.set(r, v) }
        set("wire", wire); set("auth", wire); set("owner", "synthetic-root-spoken-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token").put("expires_local", System.currentTimeMillis() + 3_600_000))
        WelcomePrefs.finish(context)
        val m = AppModel(r)
        // The screen takes its voice, ears and clock as parameters, so the automated run supplies
        // its own without the app carrying a switch for it.
        compose.setContent {
            QEnglishTheme(dark = true, arabic = ar) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    // The shell normally provides the scrolling page; the harness gives the section
                    // the same one so the screens behave exactly as they do in the app.
                    Column(
                        Modifier.fillMaxSize().testTag("page-scroll")
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                    ) {
                        SpokenInterview(m, s = m.state.collectAsState().value, onExit = {}, voiceOverride = voice, earsOverride = ears, clockOverride = { tickClock.now })
                    }
                }
            }
        }
        compose.waitUntil(20_000) {
            idle()
            m.state.value.ready && !m.state.value.busy
        }
        repeat(10) { Thread.sleep(60); compose.waitForIdle() }
    }

    /** The section is mounted directly, so the roles are the first thing on screen. */
    private fun openSpokenSection() {
        waitFor("spoken-start-iqc")
    }

    /** The interviewer asks, he answers in three goes with a stop in the middle, then stops talking. */
    private fun answerOnce(voice: FakeVoice, ears: FakeEars) {
        compose.waitUntil(10_000) { voice.pending != null }
        voice.finishSpeaking()
        compose.waitForIdle()
        compose.waitUntil(10_000) { ears.listening }
        // The recogniser reports partials every few hundred milliseconds, the way a real phone does;
        // one longer gap in the middle is a real stop on his side.
        val words = answer.split(" ")
        val chunks = 38
        val size = (words.size + chunks - 1) / chunks
        var sent = 0
        for (k in 1..chunks) {
            val end = (k * size).coerceAtMost(words.size)
            sent = end
            tickClock.now += if (k == 7) 2_300 else 950
            ears.say(words.subList(0, end).joinToString(" "))
        }
        check(sent == words.size)
        tickClock.now += 2_500
        tick(12)
        waitFor("spoken-last")
    }

    @Test fun theCallSpeaksListensAndTheReportCarriesRealNumbers() {
        val voice = FakeVoice()
        val ears = FakeEars()
        mount(voice = voice, ears = ears, start = 1_000L)
        openSpokenSection()
        shot("spoken-entry")
        shot("spoken-roles")

        compose.onNodeWithTag("spoken-start-iqc").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(10_000) { voice.pending != null }
        assertTrue(voice.spoken.first().contains("first ten minutes"))
        waitFor("spoken-question")
        shot("spoken-asking")

        // He answers out loud; the app hears it and closes the answer by itself.
        answerOnce(voice, ears)
        val last = text("spoken-last")
        assertTrue("wpm missing in: $last", last.contains("wpm"))
        assertTrue("words missing in: $last", last.contains("words"))
        assertTrue("fillers missing in: $last", last.contains("fillers"))
        shot("spoken-call")

        // It moves on by itself, and the follow-up comes from what he said (he named the 8D).
        tick(10)
        waitFor("spoken-question")
        // The next question says, in one clean phrase, which thread of his own answer it is following.
        val reason = text("spoken-reason")
        assertTrue("the reason should be one clean sentence, was: $reason", reason.startsWith("Back to what you left thin:") || reason.startsWith("Next:"))
        assertTrue("the reason should name the thread, was: $reason", reason.trim().endsWith(".") && reason.length > 12)

        // Second answer, then he ends the call and the report carries the numbers.
        answerOnce(voice, ears)
        compose.onNodeWithTag("spoken-end").performScrollTo().performClick()
        compose.waitForIdle()
        waitFor("spoken-score")
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
        shot("spoken-report")
        assertTrue(text("spoken-score").contains("out of 100"))
        assertTrue(text("spoken-wpm").contains(Regex("[0-9]")))
        assertTrue(text("spoken-fillers").contains(Regex("[0-9]")))
        assertTrue(text("spoken-attempt-0-0").contains("wpm"))
        compose.onNodeWithTag("spoken-three").performScrollTo().assertExists()
        shot("spoken-report-bottom")

        val stored = SpokenStore.parse(runBlocking { repo.draft(SpokenStore.PATH) })
        assertTrue(stored.isNotEmpty())
        val session = stored.first()
        assertTrue("turns: ${session.turns.size}", session.turns.size >= 2)
        assertTrue("wpm: ${session.wpm}", session.wpm > 60)
        assertTrue("score: ${session.score}", session.score > 0)
        val first = session.turns.first().last!!
        assertTrue("words: ${first.words}", first.words > 50)
        assertTrue("pauses: ${first.pauses}", first.pauses.any { it.ms >= 1_200 })
        assertTrue(runBlocking { repo.draft("interview:iqc-open") }.contains("LN-2412"))
    }

    /**
     * A learner who cannot tell what to do is stuck, and an empty box that looks like a frozen app
     * is worse than a sentence. The call screen has to say "speak now" in plain words, show what a
     * good answer covers, and when the microphone delivers nothing, say that instead of showing "…".
     */
    @Test fun anEmptyMicrophoneSaysWhatIsHappening() {
        val voice = FakeVoice()
        val ears = FakeEars()
        mount(voice = voice, ears = ears, start = 1_000L)
        openSpokenSection()
        compose.onNodeWithTag("spoken-start-iqc").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(10_000) { voice.pending != null }
        voice.finishSpeaking()
        compose.waitForIdle()
        compose.waitUntil(10_000) { ears.listening }

        // Speaking is the primary thing on the screen, in words, before anything is heard.
        val speak = text("spoken-speak")
        assertTrue("the screen must say to speak out loud, was: $speak", speak.contains("Speak now", ignoreCase = true))
        // And it says what a good answer is made of.
        assertTrue(text("spoken-shape").isNotEmpty())

        // Nothing reaches the microphone at all: after the silence window the screen says so.
        tick(40, 500)
        val live = text("spoken-live")
        assertTrue(
            "an empty microphone must be named, was: $live",
            live.contains("cannot hear you", ignoreCase = true) ||
                live.contains("Waiting to hear you", ignoreCase = true) ||
                live.contains("not reaching the app", ignoreCase = true),
        )
        assertTrue("the screen must not be left showing a bare ellipsis", live.trim() != "…")
    }

    @Test fun theReportNamesTheWeaknessesAndKeepsTheTwoWeekPlan() {
        val voice = FakeVoice()
        val ears = FakeEars()
        mount(voice = voice, ears = ears, start = 11_000L)
        openSpokenSection()
        compose.onNodeWithTag("spoken-start-iqc").performScrollTo().performClick()
        compose.waitForIdle()

        // One thin answer: no numbers, short, "we".
        compose.waitUntil(10_000) { voice.pending != null }
        voice.finishSpeaking()
        compose.waitForIdle()
        compose.waitUntil(10_000) { ears.listening }
        tickClock.now += 3_000
        ears.say("We checked the lot and told the supplier about it")
        tickClock.now += 2_000
        ears.say("We checked the lot and told the supplier about it and they said they will fix it")
        tickClock.now += 2_500
        tick(10)
        waitFor("spoken-last")

        compose.onNodeWithTag("spoken-end").performScrollTo().performClick()
        compose.waitForIdle()
        waitFor("spoken-score")
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
        shot("spoken-weakness-report")

        compose.onNodeWithTag("spoken-weakness-0").performScrollTo().assertExists()
        compose.onNodeWithTag("spoken-plan").performScrollTo().assertExists()
        compose.onNodeWithTag("spoken-plan-day-1").performScrollTo().assertExists()
        shot("spoken-plan")
        val before = PlanStore.parse(runBlocking { repo.draft(PlanStore.PATH) })!!
        assertEquals(14, before.days.size)
        assertTrue(before.days.none { it.done })

        compose.onNodeWithTag("spoken-plan-tick-1").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(10_000) {
            idle()
            PlanStore.parse(runBlocking { repo.draft(PlanStore.PATH) })?.days?.first()?.done == true
        }
        assertTrue(PlanStore.parse(runBlocking { repo.draft(PlanStore.PATH) })!!.days.first().done)
    }

    @Test fun repeatingTheSameQuestionIsKeptAndShowsTheChange() {
        val voice = FakeVoice()
        val ears = FakeEars()
        mount(voice = voice, ears = ears, start = 5_000L)
        openSpokenSection()
        compose.onNodeWithTag("spoken-start-iqc").performScrollTo().performClick()
        compose.waitForIdle()

        // First attempt: slow, with filler sounds and a long stop.
        compose.waitUntil(10_000) { voice.pending != null }
        voice.finishSpeaking()
        compose.waitForIdle()
        compose.waitUntil(10_000) { ears.listening }
        tickClock.now += 4_000
        ears.say("Um, in lot LN-2412 we found three covers with a scratch")
        tickClock.now += 1_600
        ears.say("Um, in lot LN-2412 we found three covers with a scratch, and uh, I put the lot on hold")
        tickClock.now += 12_000
        ears.say("Um, in lot LN-2412 we found three covers with a scratch, and uh, I put the lot on hold the same day")
        tickClock.now += 2_500
        tick(8)
        waitFor("spoken-last")

        // He says it again: faster, no fillers.
        compose.onNodeWithTag("spoken-again").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(10_000) { voice.pending != null }
        voice.finishSpeaking()
        compose.waitForIdle()
        compose.waitUntil(10_000) { ears.listening }
        tickClock.now += 6_000
        ears.say("In lot LN-2412 we found 3 covers with a 12 mm scratch against the 5 mm limit")
        tickClock.now += 8_000
        ears.say("In lot LN-2412 we found 3 covers with a 12 mm scratch against the 5 mm limit, so I put the lot on hold and wrote the NCR the same day")
        tickClock.now += 2_500
        tick(8)
        waitFor("spoken-attempt")
        assertTrue(text("spoken-attempt").contains("2"))

        compose.onNodeWithTag("spoken-end").performScrollTo().performClick()
        compose.waitForIdle()
        waitFor("spoken-score")
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
        shot("spoken-replay-report")
        assertTrue(text("spoken-attempt-0-0").contains("Attempt 1"))
        assertTrue(text("spoken-attempt-0-1").contains("Attempt 2"))
        assertTrue(text("spoken-delta-0").contains("First to last"))

        val turn = SpokenStore.parse(runBlocking { repo.draft(SpokenStore.PATH) }).first().turns.first()
        assertEquals(2, turn.attempts.size)
        assertTrue("wpm: ${turn.attempts.map { it.wpm }}", turn.attempts[1].wpm > turn.attempts[0].wpm)
        assertTrue("fillers: ${turn.attempts.map { it.fillerTotal }}", turn.attempts[1].fillerTotal < turn.attempts[0].fillerTotal)
        assertTrue(turn.attempts[0].fillerTotal >= 2)
    }

    @Test fun theSpokenCallAndReportInArabic() {
        val voice = FakeVoice()
        val ears = FakeEars()
        mount(ar = true, voice = voice, ears = ears, start = 7_000L)
        openSpokenSection()
        shot("spoken-ar-roles")
        compose.onNodeWithTag("spoken-start-iqc").performScrollTo().performClick()
        compose.waitForIdle()
        compose.waitUntil(10_000) { voice.pending != null }
        voice.finishSpeaking()
        compose.waitForIdle()
        compose.waitUntil(10_000) { ears.listening }
        tickClock.now += 8_000
        ears.say("في lot LN-2412 لقينا 3 covers فيها scratch")
        tickClock.now += 1_500
        ears.say("في lot LN-2412 لقينا 3 covers فيها scratch 12 mm وحطيت الـ lot on hold وكتبت NCR")
        tickClock.now += 9_000
        ears.say("في lot LN-2412 لقينا 3 covers فيها scratch 12 mm وحطيت الـ lot on hold وكتبت NCR، وبعد تغيير الـ fixture التلات lots اللي بعدها جت نضيفة")
        tickClock.now += 2_500
        tick(12)
        waitFor("spoken-last")
        shot("spoken-ar-call")
        compose.onNodeWithTag("spoken-end").performScrollTo().performClick()
        compose.waitForIdle()
        waitFor("spoken-score")
        repeat(6) { Thread.sleep(60); compose.waitForIdle() }
        shot("spoken-ar-report")
        assertTrue(text("spoken-score").contains("من 100"))
    }
}
