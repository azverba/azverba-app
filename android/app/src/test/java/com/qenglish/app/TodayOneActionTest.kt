package com.qenglish.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/**
 * Today opens on one action, and that action is reachable by touch and by a screen reader.
 *
 * The screen used to put three filled buttons in front of him: start the one thing, open the
 * section from the decision card, and fix a mistake. Three primary buttons is the same as none, and
 * the learner is the person who said the app does not pull him in. Today now has one primary
 * action, the one thing at the top. The decision card keeps its sentence, its figures and its
 * section; that row is a real button, 48dp tall, with the button role and a label that says which
 * section it opens, so nothing was taken away and nothing was made invisible.
 *
 * The three states that are easy to forget are here too: a first run with no history, a run with no
 * connection at all, and a run where the server answers but cannot decide. In each of them the
 * screen must not invent a number, must not show a stale last-updated time, and must not offer a
 * step that needs the server it does not have.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayOneActionTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val fixtures: JSONObject by lazy {
        JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())
    }
    private val server = MockWebServer()
    private var state = "normal"
    private val nav = mutableListOf<String>()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                val path = r.requestUrl!!.encodedPath
                if (r.method == "GET") {
                    if (state == "offline")
                        return MockResponse().setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("{\"detail\":\"Synthetic offline\"}")
                    if (path == "/today" && state == "first-run")
                        return MockResponse().setResponseCode(404)
                            .setHeader("Content-Type", "application/json")
                            .setBody("{\"detail\":\"No plan yet\"}")
                    if (path == "/today" && state == "needs-network")
                        return MockResponse().setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("{\"detail\":\"Synthetic waking server\"}")
                }
                val section = if (r.method == "GET") "get" else "post"
                val value = fixtures.getJSONObject(section).optJSONObject(path)
                return if (value != null)
                    MockResponse().setResponseCode(value.getInt("status"))
                        .setHeader("Content-Type", "application/json").setBody(value.get("body").toString())
                else MockResponse().setResponseCode(503)
                    .setHeader("Content-Type", "application/json")
                    .setBody("{\"detail\":\"Unconfigured synthetic visual route\"}")
            }
        }
        server.start()
    }

    @After fun stop() {
        server.shutdown()
        // The seeded mistake is written to the same on-device database every other UI suite reads.
        // Leaving it behind made a later drill test see a store it did not write, so the database
        // goes with the test that dirtied it.
        ApplicationProvider.getApplicationContext<android.content.Context>().deleteDatabase("learning.db")
    }

    private fun model(): AppModel {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("learning.db")
        val repo = Repository(context)
        val wire = Retrofit.Builder().baseUrl(server.url("/"))
            .client(okhttp3.OkHttpClient.Builder().callTimeout(3, TimeUnit.SECONDS).build())
            .build().create(Wire::class.java)
        fun set(name: String, value: Any) {
            Repository::class.java.getDeclaredField(name).apply { isAccessible = true }.set(repo, value)
        }
        set("wire", wire); set("auth", wire); set("owner", "synthetic-today-learner")
        set("session", JSONObject().put("access_token", "synthetic-not-a-live-token")
            .put("expires_local", System.currentTimeMillis() + 3_600_000))
        val model = AppModel(repo)
        compose.awaitCondition(5_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            model.state.value.ready
        }
        set("signedIn", true)
        repeat(10) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        set("signedIn", true)
        // One mistake of his own, written through the app's own store rather than faked in the
        // screen: the card and its button are on the screen in every run of this test.
        kotlinx.coroutines.runBlocking {
            MistakeBook.capture(repo,
                JSONObject().put("feedback", JSONObject().put("errors", org.json.JSONArray().put(
                    JSONObject().put("original", "found 12 scratch").put("corrected", "found 12 scratches")
                        .put("rule_en", "plural").put("category", "plural_noun")))),
                "We found 12 scratch in lot 7782 during inspection.")
        }
        return model
    }

    private fun screenshot(name: String) {
        // The Android workflow uploads build/reports/tests/testDebugUnitTest with each test chunk,
        // so a picture written here rides along with the run's own artifacts.
        val f = File("build/reports/tests/testDebugUnitTest/evidence/$name.png")
        f.parentFile?.mkdirs()
        val view = compose.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { view.draw(Canvas(image)) }
        f.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // The language is a state the test can flip, so one test can draw the same screen in both and
    // compare what was actually painted. Compose allows one setContent per test.
    private val language = androidx.compose.runtime.mutableStateOf(false)
    private var contentSet = false

    /** Today itself, with navigation recorded, so a tap can be checked by where it goes. */
    private fun show(ar: Boolean, scenario: String = "normal") {
        state = scenario
        nav.clear()
        language.value = ar
        if (contentSet) {
            compose.waitForIdle()
            compose.awaitCondition(15_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithTag("one-thing-start").fetchSemanticsNodes().isNotEmpty() &&
                    (scenario != "normal" ||
                        compose.onAllNodesWithTag("today-decision-open").fetchSemanticsNodes().isNotEmpty())
            }
            return
        }
        contentSet = true
        val model = model()
        compose.setContent {
            val base by model.state.collectAsState()
            val ar = language.value
            val s = base.copy(arabic = ar, signedIn = true)
            QEnglishTheme(dark = false, arabic = ar) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                        WorkHome(model, s) { route, detail -> nav.add("$route|$detail") }
                    }
                }
            }
        }
        compose.waitForIdle()
        // Wait for the screen to settle rather than sleeping: the one thing is the last thing to
        // arrive, and its presence is what every assertion below stands on.
        compose.awaitCondition(15_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("one-thing-start").fetchSemanticsNodes().isNotEmpty() &&
                (scenario != "normal" ||
                    compose.onAllNodesWithTag("today-decision-open").fetchSemanticsNodes().isNotEmpty())
        }
    }

    private fun assertNoInventedFigures() {
        // The rule is not "no figures", it is "no figure the server did not give". This test's
        // server does answer /analytics, and it answers streak 1 with one active day, so the count
        // line is allowed to be there and allowed to read exactly that. A zero dressed up as a
        // fact, a figure the server never sent, or a line on a screen whose analytics failed (the
        // offline case) all still fail here.
        val countLines = compose.onAllNodesWithTag("one-thing-count").fetchSemanticsNodes()
        if (countLines.isNotEmpty()) {
            val shown = countLines.first().config.getOrNull(SemanticsProperties.Text)
                ?.joinToString(" ") { it.text }.orEmpty()
            assertEquals(
                "the count line may only repeat the figures the server gave",
                "1 this week · 1-day streak",
                shown,
            )
        }
        // And nothing may claim a last-updated time it does not have.
        compose.onAllNodesWithText("last update", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("آخر تحديث", substring = true).assertCountEquals(0)
    }

    @Test fun todayOpensOnOneActionInEnglish() {
        show(ar = false)
        screenshot("today-en")
        compose.onAllNodesWithTag("one-thing-start").assertCountEquals(1)
        compose.onAllNodesWithText("Start now").assertCountEquals(1)
        // The row is there, it is a button, it is tall enough to hit, and it says what it opens.
        val row = compose.onNodeWithTag("today-decision-open")
        row.assertExists()
        row.assertHasClickAction()
        row.assertHeightIsAtLeast(48.dp)
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        row.assert(hasContentDescription("Open ", substring = true))
        // The row shows one of the app's own sections, and it says so with an arrow that points
        // the way the page reads.
        compose.onAllNodesWithTag("today-decision-arrow-ltr", useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithTag("today-decision-arrow-rtl", useUnmergedTree = true).assertCountEquals(0)
        val shown = sectionShownBy(row)
        // Tapping it goes to that section, with that section's key, once.
        row.performClick()
        compose.waitForIdle()
        assertEquals("one tap, one navigation, got $nav", 1, nav.size)
        assertEquals("the row opens the section it names, with its key",
            "${shown.route}|${if (shown.route == "section") shown.key else ""}", nav[0])
        // The second primary button that used to sit in the decision card stays gone.
        compose.onAllNodesWithText("Open ", substring = true).assertCountEquals(0)
    }

    @Test fun todayOpensOnOneActionInArabic() {
        show(ar = true)
        screenshot("today-ar")
        compose.onAllNodesWithTag("one-thing-start").assertCountEquals(1)
        compose.onAllNodesWithText("ابدأ دلوقتي").assertCountEquals(1)
        val row = compose.onNodeWithTag("today-decision-open")
        row.assertExists()
        row.assertHasClickAction()
        row.assertHeightIsAtLeast(48.dp)
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        row.assert(hasContentDescription("افتح", substring = true))
        // In Arabic the row reads right to left, and the arrow points the way the eye is going.
        compose.onAllNodesWithTag("today-decision-arrow-rtl", useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithTag("today-decision-arrow-ltr", useUnmergedTree = true).assertCountEquals(0)
        val shown = sectionShownBy(row)
        // The name in the row is the name in the nav bar, so the Arabic screen does not say
        // "7. Learn" under a tab that says "تعلّم". The lesson itself stays English.
        val rowText = row.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)
            ?.joinToString(" ") { it.text }.orEmpty()
        assertTrue("the row must name its section the way the nav does, got \"$rowText\"",
            rowText.contains("${shown.number}. ${shown.titleAr}"))
        row.performClick()
        compose.waitForIdle()
        assertEquals("one tap, one navigation, got $nav", 1, nav.size)
        assertEquals("the row opens the section it names, with its key",
            "${shown.route}|${if (shown.route == "section") shown.key else ""}", nav[0])
        compose.onAllNodesWithText("افتح القسم").assertCountEquals(0)
    }

    @Test fun theMistakesActionIsOneButtonThatCountsOnce() {
        show(ar = false)
        // A mistake of his own is seeded before the screen is drawn, so this is never skipped: the
        // action must be there, be one button, be tall enough, and navigate exactly once.
        compose.onAllNodesWithTag("mistakes-open").assertCountEquals(1)
        compose.onNodeWithTag("mistakes-open").assertHasClickAction()
        compose.onNodeWithTag("mistakes-open").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("mistakes-open").performClick()
        compose.waitForIdle()
        assertEquals("the mistakes button navigates once", 1, nav.count { it.startsWith("mistakes|") })
    }


    private fun arrowTag(ar: Boolean) = if (ar) "today-decision-arrow-rtl" else "today-decision-arrow-ltr"

    /** The chevron's pixels, cut out of the drawn screen. */
    private fun arrowPixels(ar: Boolean): Bitmap {
        compose.waitForIdle()
        val bounds = compose.onNodeWithTag(arrowTag(ar), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInWindow
        val view = compose.activity.window.decorView
        val full = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { view.draw(Canvas(full)) }
        val left = bounds.left.toInt().coerceIn(0, full.width - 1)
        val top = bounds.top.toInt().coerceIn(0, full.height - 1)
        val w = bounds.width.toInt().coerceAtLeast(1).coerceAtMost(full.width - left)
        val h = bounds.height.toInt().coerceAtLeast(1).coerceAtMost(full.height - top)
        return Bitmap.createBitmap(full, left, top, w, h)
    }

    /**
     * Which end of the drawn chevron the point is on. The point end only has ink near the middle
     * of the box, so its ink is short; the open end has ink from top to bottom. This is read off
     * the drawn pixels, so it cannot agree with a tag while disagreeing with the picture.
     */
    private fun tipSide(bm: Bitmap): String {
        val w = bm.width
        val h = bm.height
        val px = IntArray(w * h).also { bm.getPixels(it, 0, w, 0, 0, w, h) }
        val background = px.toList().groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key
        fun inkHeight(from: Int, to: Int): Int {
            var top = -1
            var bottom = -1
            for (y in 0 until h) for (x in from until to) {
                if (px[y * w + x] != background) {
                    if (top < 0) top = y
                    bottom = y
                }
            }
            return if (top < 0) 0 else bottom - top + 1
        }
        val third = (w / 3).coerceAtLeast(1)
        val open = inkHeight(0, third)
        val point = inkHeight(w - third, w)
        return when {
            point < open -> "right"
            open < point -> "left"
            else -> "neither end (ink is the same height at both ends)"
        }
    }

    /**
     * The arrow has to point where the page reads, and a tag that says "rtl" proves nothing if the
     * pixels disagree. So this draws the screen in both languages, cuts the chevron out of each
     * picture and measures which end of the drawn shape the point is on. A glyph that still pointed
     * right would measure right in both, and nothing at all drawn measures neither.
     */
    @Test fun theArrowIsDrawnPointingTheWayEachLanguageReads() {
        show(ar = false)
        val englishTip = tipSide(arrowPixels(ar = false))
        show(ar = true)
        val arabicTip = tipSide(arrowPixels(ar = true))
        assertEquals("the English chevron is drawn pointing right", "right", englishTip)
        assertEquals("the Arabic chevron is drawn pointing left", "left", arabicTip)
    }

    /** The section the decision row is showing, found by its own title, so the tap can be checked. */
    private fun sectionShownBy(row: SemanticsNodeInteraction): PlanSection {
        val text = row.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)
            ?.joinToString(" ") { it.text }.orEmpty()
        val shown = PLAN_SECTIONS.firstOrNull { text.contains(it.title) || text.contains(it.titleAr) }
        requireNotNull(shown) { "the row does not name one of the app's sections: $text" }
        return shown
    }

    @Test fun aFirstRunWithNoHistoryStillHasSomethingToDo() {
        show(ar = false, scenario = "first-run")
        screenshot("today-first-run")
        // No plan yet: the screen asks for the diagnostic instead of inventing a decision.
        compose.onAllNodesWithText("Find your starting point").assertCountEquals(1)
        compose.onAllNodesWithText("Start or resume assessment").assertCountEquals(1)
        // And the one thing is still there, from the course that ships inside the app.
        compose.onAllNodesWithTag("one-thing-start").assertCountEquals(1)
        assertNoInventedFigures()
    }

    @Test fun withNoConnectionTodayIsStillUsable() {
        show(ar = false, scenario = "offline")
        screenshot("today-offline")
        // Nothing from the account can be read, and the screen still offers the next lesson from
        // the copy inside the app rather than an empty page.
        compose.onAllNodesWithTag("one-thing-title").assertCountEquals(1)
        compose.onNodeWithTag("one-thing-start").assertIsEnabled()
        assertNoInventedFigures()
    }

    @Test fun aWakingServerDoesNotInventADecision() {
        show(ar = false, scenario = "needs-network")
        screenshot("today-needs-network")
        // The plan cannot be read. The screen stays usable, the one thing is still there from the
        // course inside the app, and no second primary action appears to fill the gap.
        compose.onAllNodesWithTag("one-thing-start").assertCountEquals(1)
        compose.onAllNodesWithText("Open ", substring = true).assertCountEquals(0)
        assertNoInventedFigures()
    }
}
