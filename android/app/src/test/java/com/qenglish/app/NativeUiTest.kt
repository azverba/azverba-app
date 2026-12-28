package com.qenglish.app

import android.app.Application
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NativeUiTest {
    @get:Rule
    val compose =
        androidx.compose.ui.test.junit4.createAndroidComposeRule<
            androidx.activity.ComponentActivity
        >()

    private fun screenshot(name: String) {
        val out = File("build/screenshots/$name.png")
        out.parentFile?.mkdirs()
        out.outputStream().use {
            android.graphics.Bitmap.createBitmap(
                    compose.activity.window.decorView.width,
                    compose.activity.window.decorView.height,
                    android.graphics.Bitmap.Config.ARGB_8888,
                )
                .apply {
                    compose.runOnIdle {
                        compose.activity.window.decorView.draw(android.graphics.Canvas(this))
                    }
                }
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun azverbaWelcomeArabicDark() {
        compose.setContent { QEnglishTheme(dark=true,arabic=true) { WelcomeTour(AppState(ready=true,arabic=true),{}, {}) } }
        compose.onNodeWithText("Azverba").assertExists()
        compose.onNodeWithText("أهلاً بيك، أنا عبدالعزيز عمرو.").assertExists()
        compose.runOnIdle {
            val roots=android.view.inspector.WindowInspector.getGlobalWindowViews()
            val view=roots.last()
            val bitmap=android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            File("build/screenshots/azverba-welcome-ar-dark.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
        }
    }
    @Test fun azverbaLearningBandsLight() {
        compose.setContent { QEnglishTheme { androidx.compose.foundation.layout.Column { Brand(); PathSelector("beginner",AppState(ready=true)){} } } }
        compose.onNodeWithText("Beginner A1/A2").assertExists()
        screenshot("azverba-learn-bands-light")
    }
    @Test
    fun localReportSelectionSendsOnlyDictionaryIds() {
        var sent=listOf<String>()
        compose.setContent { MaterialTheme { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            ReportPractice(AppState(ready=true),"qa") {ids,done->sent=ids;done("Saved without report text")}
        } } }
        compose.onNodeWithText("Open report practice").performClick()
        compose.onNodeWithText("Use fictional example").performScrollTo().performClick()
        compose.onNodeWithText("Find language locally").performScrollTo().performClick()
        compose.onAllNodes(isToggleable())[4].performScrollTo()
        screenshot("qenglish041-report-matches")
        compose.onAllNodes(isToggleable())[0].performScrollTo().performClick()
        compose.onNodeWithText("Save 1 selected items to my account").performScrollTo().performClick()
        assertEquals(listOf("inspection"),sent)
        compose.onNodeWithText("Saved without report text").assertExists()
        compose.onNodeWithText("Clear report and results").performScrollTo().performClick()
        compose.onNodeWithText("Matched terms").assertDoesNotExist()
    }

    @Test
    fun presentationConceptRendersInArabicWithoutChangingEnglishDirection(){
        val data=org.json.JSONObject(javaClass.getResource("/presentation041.json")!!.readText())
        compose.setContent { MaterialTheme { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) { androidx.compose.foundation.layout.Column { PathSelector("presentations",AppState(arabic=true)){}; Panel {LessonTextBlock(data.a("blocks").getJSONObject(0),AppState(arabic=true))} } } } }
        compose.onNodeWithText("Presentations / العروض").assertExists()
        compose.onNodeWithText("Practical concept").assertExists()
        screenshot("qenglish041-presentation-ar")
    }

    @Test
    fun dailyBriefingQuestionsRenderWithoutStartingAi(){
        val data=org.json.JSONObject(javaClass.getResource("/briefing041.json")!!.readText())
        compose.setContent { MaterialTheme { androidx.compose.foundation.layout.Column { ScenarioStudy(data,AppState(ready=true)) } } }
        compose.onNodeWithText("Model dialogue").assertExists()
        screenshot("qenglish041-briefing")
    }

    @Test
    fun staticScenarioStudyRendersBeforeAnyAiSession() {
        val data=org.json.JSONObject(javaClass.getResource("/scenario04.json")!!.readText())
        compose.setContent { MaterialTheme { androidx.compose.foundation.layout.Column { ScenarioStudy(data,AppState(ready=true)) } } }
        compose.onNodeWithText("Model dialogue").assertExists()
        screenshot("qenglish04-scenario")
    }

    @Test
    fun contextualWritingRendersFictionalExample() {
        val data=org.json.JSONObject(javaClass.getResource("/writing04.json")!!.readText())
        compose.setContent { MaterialTheme { androidx.compose.foundation.layout.Column { TemplateGuidance(data) } } }
        compose.onNodeWithText("Separate the requirement, objective evidence and gap.").assertExists()
        screenshot("qenglish04-writing")
    }

    @Test
    fun sparseProgressShowsEvidenceLimits() {
        compose.setContent { MaterialTheme { ProgressEvidence(org.json.JSONObject("{}"),AppState(ready=true,arabic=true)) } }
        compose.onNodeWithText("No saved exercise evidence yet.").assertExists()
        compose.onNodeWithText("Not enough different checks for comparison yet (six required per skill).").assertExists()
        screenshot("qenglish04-evidence-empty")
    }

    @Test
    fun learningPathBandsRenderWithoutAssignedLevel() {
        compose.setContent { MaterialTheme { PathSelector("beginner", AppState(ready=true)) {} } }
        compose.onNodeWithText("Beginner A1/A2").assertExists()
        compose.onNodeWithText("Advanced C1/C2").assertExists()
        screenshot("qenglish04-paths")
    }

    /**
     * There is no login gate: the app opens on Today without an account. This screen is the
     * optional sync door reached from Settings, so it says so instead of asking for a password
     * as if the app needed one. Asserted on the words that make that offer, not on a "welcome
     * back" greeting that only made sense when an account was mandatory.
     */
    @Test
    fun loginScreenOffersOptionalSyncAndNeedsBothFields() {
        val repo = Repository(ApplicationProvider.getApplicationContext())
        val m = AppModel(repo)
        compose.setContent { MaterialTheme { Login(m, AppState(ready = true)) } }
        compose.onNodeWithTag("login-portrait").assertExists()
        compose.onNodeWithText("Sign in to sync (optional)").assertExists()
        compose.onNodeWithText("Your next step,\nin better English.").assertExists()
        compose.onNodeWithText("Sign in").assertIsNotEnabled()
        compose.onNodeWithText("Developed by Abdelaziz Amr").assertExists()
        screenshot("qenglish-native-login-en")
    }

    @Test
    fun arabicLoginRenders() {
        val m = AppModel(Repository(ApplicationProvider.getApplicationContext()))
        compose.setContent {
            MaterialTheme {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides
                        androidx.compose.ui.unit.LayoutDirection.Rtl
                ) {
                    Login(m, AppState(ready = true, arabic = true))
                }
            }
        }
        compose.onNodeWithText("دخول للمزامنة (اختياري)").assertExists()
        compose.onNodeWithText("خطوتك الجاية،\nبإنجليزي أقوى.").assertExists()
        compose.onNodeWithText("دخول").assertIsNotEnabled()
        screenshot("qenglish-native-login-ar")
    }

    @Test
    fun roomQueueIsAccountScopedAndPersistent() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db =
            androidx.room.Room.inMemoryDatabaseBuilder(ctx, LocalDb::class.java)
                .allowMainThreadQueries()
                .build()
        val dao = db.dao()
        try {
            dao.save(Cached("a", "lessons/1", "lesson a"))
            assertNull(dao.cached("b", "lessons/1"))
            assertEquals("lesson a", dao.cached("a", "lessons/1")!!.body)
            dao.enqueue(Pending("id1", "a", "lessons/1/exercises/1/answer", "{}"))
            assertEquals(1, dao.pending("a").size)
            assertTrue(dao.pending("b").isEmpty())
            dao.remove("id1")
            assertTrue(dao.pending("a").isEmpty())
            dao.clearCache()
            assertNull(dao.cached("a", "lessons/1"))
        } finally {
            db.close()
        }
    }

    @Test
    fun reminderIsOptInAndCanBeTurnedOff() {
        val c = ApplicationProvider.getApplicationContext<android.content.Context>()
        DailyReminder.disable(c)
        compose.setContent { MaterialTheme { ReminderSettings() } }
        compose.onNodeWithText("Daily reminder / التذكير اليومي").assertExists()
        compose.onNode(isToggleable()).assertIsOff()
        DailyReminder.prefs(c)
            .edit()
            .putBoolean("enabled", true)
            .putInt("hour", 20)
            .putInt("minute", 15)
            .commit()
        DailyReminder.schedule(c)
        assertTrue(
            org.robolectric.Shadows.shadowOf(
                    c.getSystemService(android.app.AlarmManager::class.java)
                )
                .scheduledAlarms
                .isNotEmpty()
        )
        DailyReminder.disable(c)
        assertFalse(DailyReminder.prefs(c).getBoolean("enabled", true))
        assertTrue(
            org.robolectric.Shadows.shadowOf(
                    c.getSystemService(android.app.AlarmManager::class.java)
                )
                .scheduledAlarms
                .isEmpty()
        )
        screenshot("qenglish-reminders")
    }

    @Test
    fun insightsRenderWithoutInventedTime() {
        val d =
            org.json.JSONObject(
                """{"completed_lessons":2,"available_lessons":26,"curriculum_completion_percent":8,"streak":2,"weekly_actions":4,"monthly_actions":6,"recorded_hours":null,"recall_percent":75,"cards":{"due":3,"difficult":1},"plan":{"done":1,"total":4}}"""
            )
        compose.setContent { MaterialTheme { InsightsSummary(d, AppState(ready = true)) } }
        compose.onNodeWithText("Your saved learning progress").assertExists()
        compose.onNodeWithText("Recorded engaged hours: not recorded").assertExists()
        screenshot("qenglish03-insights")
    }

    @Test
    fun arabicInsightsRenderWithRtl() {
        val d =
            org.json.JSONObject(
                """{"completed_lessons":1,"available_lessons":26,"curriculum_completion_percent":4,"streak":1,"weekly_actions":2,"monthly_actions":2,"recorded_hours":null,"recall_percent":null,"cards":{"due":2,"difficult":0},"plan":{"done":0,"total":0},"daily_goal":{"completed":true},"weekly_challenge":{"active_days":1},"badges":["1 lessons completed"]}"""
            )
        compose.setContent {
            MaterialTheme {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides
                        androidx.compose.ui.unit.LayoutDirection.Rtl
                ) {
                    InsightsSummary(d, AppState(ready = true, arabic = true))
                }
            }
        }
        compose.onNodeWithText("تقدمك المحفوظ").assertExists()
        screenshot("qenglish03-insights-ar")
    }

    @Test
    fun offlineQueuePersistsAndRetriesWithoutCrossingAccounts() = runBlocking {
        val c = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "qe03-queue-test.db"
        c.deleteDatabase(name)
        fun open() =
            androidx.room.Room.databaseBuilder(c, LocalDb::class.java, name)
                .allowMainThreadQueries()
                .build()
        var db = open()
        try {
            db.dao().save(Cached("a", "lessons/1", "saved lesson"))
            db.dao()
                .enqueue(
                    Pending("attempt-a", "a", "lessons/1/check", "{\"client_id\":\"attempt-a\"}")
                )
            db.dao().enqueue(Pending("attempt-b", "b", "lessons/2/check", "{}"))
            db.close()
            db = open()
            assertEquals("saved lesson", db.dao().cached("a", "lessons/1")!!.body)
            assertNull(db.dao().cached("b", "lessons/1"))
            try {
                drainQueue(db.dao(), "a") { throw java.io.IOException("offline") }
                fail("must preserve failed send")
            } catch (expected: java.io.IOException) {}
            assertEquals(1, db.dao().pending("a").size)
            val sent = mutableListOf<Pending>()
            assertEquals(1, drainQueue(db.dao(), "a") { sent.add(it) })
            assertEquals("attempt-a", sent.single().id)
            assertTrue(sent.single().body.contains("attempt-a"))
            assertTrue(db.dao().pending("a").isEmpty())
            assertEquals(1, db.dao().pending("b").size)
        } finally {
            db.close()
            c.deleteDatabase(name)
        }
    }
}
