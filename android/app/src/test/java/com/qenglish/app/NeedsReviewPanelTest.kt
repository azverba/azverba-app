package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The needs-review panel itself, drawn: the Arabic title is on screen, a module-final lesson
 * reads as a module review rather than an empty level with zero minutes, and Retry opens the
 * lesson it sits beside.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NeedsReviewPanelTest {
    @get:Rule
    val compose =
        androidx.compose.ui.test.junit4.createAndroidComposeRule<
            androidx.activity.ComponentActivity
        >()

    private fun lesson(id: String, titleAr: String, moduleFinal: Boolean) =
        JSONObject()
            .put("id", id)
            .put("title", "Lesson $id")
            .put("title_ar", titleAr)
            .put("completion_state", "needs_review")
            .put("progress_unavailable", false)
            .put("module_final", moduleFinal)
            .put("cefr", if (moduleFinal) "" else "B1")
            .put("minutes", if (moduleFinal) 0 else 12)

    @Test
    fun thePanelDrawsInArabicAndRetryOpensTheLesson() {
        var opened = ""
        val queue =
            listOf(
                lesson("retry-normal", "درس الجودة", moduleFinal = false),
                lesson("retry-review", "مراجعة الجودة", moduleFinal = true),
            )
        compose.setContent {
            QEnglishTheme(dark = false, arabic = true) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                        NeedsReviewPanel(AppState(ready = true, signedIn = true, arabic = true), queue) { route, id ->
                            opened = "$route/$id"
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("محتاج مراجعة — عيد دول").assertExists()
        compose.onNodeWithText("درس الجودة").assertExists()
        compose.onNodeWithText("B1 · 12 دقيقة").assertExists()
        compose.onNodeWithText("مراجعة الوحدة").assertExists()
        // No empty level with zero minutes anywhere on the panel.
        assertEquals(
            0,
            compose.onAllNodesWithText("0 دقيقة", substring = true).fetchSemanticsNodes().size,
        )
        compose.onAllNodesWithText("عيد المحاولة")[1].performScrollTo().performClick()
        assertEquals("lesson/retry-review", opened)
    }

    /** The module row for a needs-review lesson points up at the panel; it is not a dead row. */
    @Test
    fun theModuleRowPointsAtThePanelWithoutOfferingRetryAgain() {
        compose.setContent {
            QEnglishTheme(dark = false, arabic = true) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(20.dp)) {
                        ModuleLessonRow(
                            AppState(ready = true, signedIn = true, arabic = true),
                            lesson("retry-normal", "درس الجودة", moduleFinal = false),
                        ) { _, _ -> }
                    }
                }
            }
        }
        compose.onNodeWithText("درس الجودة").assertExists()
        compose.onNodeWithText("محتاج مراجعة — عيدها من فوق").assertExists()
        assertEquals(
            0,
            compose.onAllNodesWithText("افتح الدرس").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            compose.onAllNodesWithText("عيد المحاولة").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun anEmptyQueueDrawsNoPanel() {
        compose.setContent {
            QEnglishTheme(dark = false, arabic = true) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    NeedsReviewPanel(AppState(ready = true, signedIn = true, arabic = true), emptyList()) { _, _ -> }
                }
            }
        }
        assertEquals(
            0,
            compose.onAllNodesWithText("محتاج مراجعة", substring = true).fetchSemanticsNodes().size,
        )
    }
}
