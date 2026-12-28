package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PracticeStudioUiTest {
    @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private fun show(ar:Boolean=false) {
        val model=AppModel(Repository(ApplicationProvider.getApplicationContext()))
        compose.setContent { QEnglishTheme(arabic=ar,dark=false) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                PracticeStudio(model,AppState(ready=true,arabic=ar))
            }
        } }
    }
    private fun shot(name:String) {
        val file=File("build/screenshots05/$name.png");file.parentFile!!.mkdirs()
        val decor=compose.activity.window.decorView
        val bitmap=android.graphics.Bitmap.createBitmap(decor.width,decor.height,android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnIdle {decor.draw(android.graphics.Canvas(bitmap))}
        file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun englishAndStudyTargetsRender() {
        show();compose.onNodeWithText("Practice Studio").assertExists()
        compose.onNodeWithText("C2").assertExists();shot("practice-en")
        compose.onNodeWithText("C2").performScrollTo().performClick()
        compose.onNodeWithText("Make a proportionate recommendation under uncertainty").performScrollTo().assertExists()
        shot("practice-c2")
    }
    @Test fun arabicLessonHasEnglishEvidenceAndArabicSupport() {
        show(true);compose.onNodeWithText("تدريب عملي").assertExists();shot("practice-ar")
        compose.onNodeWithText("تسليم نتيجة الفحص بجمل واضحة").performScrollTo().assertExists()
        shot("practice-ar-record")
    }
    @Test fun emptyDraftGetsFeatureReviewNotPassOrLanguageScore() {
        show();compose.onNodeWithText("Check features locally").performScrollTo().performClick()
        compose.onNodeWithText("Detected features, not a language grade").performScrollTo().assertExists()
        compose.onAllNodesWithText("0 words").assertCountEquals(2)
        shot("practice-local-check")
        compose.onNodeWithText("Compare an annotated model").performScrollTo().performClick()
        compose.onNodeWithText("One possible response, not the only answer").performScrollTo().assertExists()
        shot("practice-model")
    }
}
