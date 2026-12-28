package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import org.json.JSONObject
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
class PersonalPhraseUiTest {
    @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private fun shot(name:String) {
        val file=java.io.File("build/screenshots05/$name.png");file.parentFile!!.mkdirs()
        val decor=compose.activity.window.decorView
        val bitmap=android.graphics.Bitmap.createBitmap(decor.width,decor.height,android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnIdle {decor.draw(android.graphics.Canvas(bitmap))}
        file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun explicitFourFieldsOnlyNoSourceReportAndSuccessClearsFields() {
        var sent:JSONObject?=null
        compose.setContent {QEnglishTheme(arabic=false,dark=false) {Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
            PersonalPhraseForm(AppState(ready=true),"connector latch",1,0) {fields,done->sent=fields;done(true,"Saved by local test callback.")}
        }}}
        compose.waitForIdle();assertNull(sent)
        compose.onNodeWithText("connector latch").assertExists()
        compose.onNodeWithText("Arabic meaning you have checked").performScrollTo().performTextInput("لسان تثبيت الموصل")
        compose.onNodeWithText("Your own English definition").performScrollTo().performTextInput("A part that holds a connector in position.")
        compose.onNodeWithText("Fictional example, optional").performScrollTo().performTextInput("Check the latch on the fictional sample.")
        shot("personal-phrase-en")
        compose.onNodeWithText("Save my private phrase for review").performScrollTo().performClick();compose.waitForIdle()
        assertEquals(setOf("term","arabic","definition","example"),sent!!.keys().asSequence().toSet())
        assertEquals("connector latch",sent!!.s("term"));assertFalse(sent!!.has("raw_report"))
        compose.onNodeWithText("Saved by local test callback.").performScrollTo().assertExists()
        compose.onNodeWithText("connector latch").assertDoesNotExist()
    }
    @Test fun arabicFieldsExplainThePrivateExplicitSave() {
        compose.setContent {QEnglishTheme(arabic=true,dark=false) {Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
            PersonalPhraseForm(AppState(ready=true,arabic=true),"connector latch",1,0) {_,_->fail("No automatic save")}
        }}}
        compose.onNodeWithText("ضيف المعنى اللي راجعته بنفسك").assertExists()
        compose.onNodeWithText("احفظ العبارة الخاصة للمراجعة").performScrollTo().assertIsNotEnabled()
        shot("personal-phrase-ar")
    }
}
