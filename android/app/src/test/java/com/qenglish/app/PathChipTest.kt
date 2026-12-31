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
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The study-band row on Learn, and what it says about the learner's choice.
 *
 * The empty path id is a real choice here - it is the "All lessons" chip - so a chip drawn as
 * selected from `path == id` alone drew "All lessons" as picked before the learner had picked
 * anything. `picked` is what separates "nothing chosen yet" from "all lessons chosen", and these
 * tests hold that line: nothing selected until a choice exists, the empty id selected once it
 * does, and a click reporting the id it stands for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PathChipTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val bands =
        listOf(
            "Beginner A1/A2",
            "Intermediate B1/B2",
            "Advanced C1/C2",
            "Presentations / العروض",
        )
    private val allLessons = "All lessons / كل الدروس"

    private fun show(path: String, picked: Boolean, onSelect: (String) -> Unit = {}) {
        val state = AppState(ready = true, arabic = false)
        compose.setContent {
            QEnglishTheme(dark = false, arabic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(20.dp)
                    ) {
                        PathSelector(path, state, picked, onSelect)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun nothingPickedLeavesEveryChipUnselected() {
        show("", picked = false)
        bands.forEach { compose.onNodeWithText(it).assertIsNotSelected() }
        compose.onNodeWithText(allLessons).assertIsNotSelected()
    }

    @Test
    fun allLessonsIsSelectedOnlyAfterTheLearnerHasPickedIt() {
        show("", picked = true)
        compose.onNodeWithText(allLessons).assertIsSelected()
        bands.forEach { compose.onNodeWithText(it).assertIsNotSelected() }
    }

    @Test
    fun aPickedBandIsTheOnlySelectedChip() {
        show("intermediate", picked = true)
        compose.onNodeWithText("Intermediate B1/B2").assertIsSelected()
        compose.onNodeWithText(allLessons).assertIsNotSelected()
        compose.onNodeWithText("Beginner A1/A2").assertIsNotSelected()
    }

    @Test
    fun pickingAChipReportsItsId() {
        var chosen = "not called"
        show("", picked = false) { chosen = it }
        compose.onNodeWithText("Beginner A1/A2").performClick()
        assertEquals("beginner", chosen)
    }
}
