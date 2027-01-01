package com.qenglish.app
import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HandoffPathUiTest {
 @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
 private lateinit var repo:Repository
 private val pack=JSONObject(javaClass.getResource("/handoff_path11.json")!!.readText())
 private val storage="handoff11:${pack.s("version")}"
 private fun show(ar:Boolean=false,owner:String="local-path-${UUID.randomUUID()}",raw:String=""){
  repo=Repository(ApplicationProvider.getApplicationContext())
  val m=AppModel(repo)
  // Opening the model restores the session on its own coroutine, which resets the owner to this
  // device's local profile id. The owner and the seeded record are set only after that has landed;
  // otherwise the screen reads another owner's records and saves a fresh state over nothing.
  runBlocking{val deadline=System.currentTimeMillis()+10_000
   while(!m.state.value.ready&&System.currentTimeMillis()<deadline){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(20)}}
  Repository::class.java.getDeclaredField("owner").apply{isAccessible=true}.set(repo,owner)
  if(raw.isNotBlank())runBlocking{repo.draft(storage,raw)}
  compose.setContent{QEnglishTheme(arabic=ar,dark=false){Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)){InspectionPath(m,AppState(ready=true,arabic=ar),path=2)}}}
 }
 // The app's saves run on Room's IO executor and post their result back to the main looper. A
 // wait that blocks the main thread in runBlocking without pumping that looper lets a background
 // save resume the compose apply on the IO thread, which throws CalledFromWrongThreadException
 // ("Expected: SDK 34 Main Thread Calling: arch_disk_io_0"). Idling the looper on every turn is
 // what the other UI tests here do, and it keeps the apply on the main thread.
 private fun idle(){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()}
 private fun saved(check:(JSONObject)->Boolean):Boolean{idle();return runBlocking{runCatching{check(JSONObject(repo.draft(storage)))}.getOrDefault(false)}}
 private fun shot(name:String){val f=File("build/screenshots11/$name.png");f.parentFile!!.mkdirs();val decor=compose.activity.window.decorView;val b=android.graphics.Bitmap.createBitmap(decor.width,decor.height,android.graphics.Bitmap.Config.ARGB_8888);compose.runOnIdle{decor.draw(android.graphics.Canvas(b))};f.outputStream().use{b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 @Test fun firstChoiceDraftModelRevisionAndNextSkill(){
  show();compose.onNodeWithText("Compare model after first snapshot").performScrollTo().assertIsNotEnabled()
  compose.onNodeWithText("Open transcript").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
  // The label flips on the next recomposition, not on the click. Asserting it on the same line worked
  // on an idle machine and failed about once in ten chunked runs, where 112 other classes have just
  // been through the same runner. Wait for the node, then assert it exactly as before.
  compose.waitUntil(10_000){compose.onAllNodesWithText("Hide transcript").fetchSemanticsNodes().isNotEmpty()}
  compose.onNodeWithText("Hide transcript").assertExists();shot("path-listening-en")
  val c=pack.a("steps").getJSONObject(0)
  c.a("questions").objects().forEach{q->compose.onNodeWithTag("path-choice:${q.s("id")}:${if(q.s("id")=="q1")"1" else "0"}").performScrollTo().performClick()}
  compose.onNodeWithText("Check supplied choices").performScrollTo().performClick()
  compose.onNodeWithTag("path-draft").performScrollTo().performTextReplacement(c.s("model"))
  compose.onNodeWithTag("path-draft").assertTextContains(c.s("model"))
  compose.waitUntil(10000){saved{w->w.a("steps").getJSONObject(0).s("text").isNotBlank()}}
  compose.onNodeWithText("Keep first snapshot").performScrollTo().assertIsEnabled().performClick()
  compose.waitUntil(10000){saved{w->w.a("steps").getJSONObject(0).a("snapshots").length()==1}}
  compose.onNodeWithText("Compare model after first snapshot").performScrollTo().assertIsEnabled().performClick()
  // The panel appears on the next recomposition, not on the click: wait for it, then assert as before.
  compose.waitUntil(10_000){compose.onAllNodesWithText("One possible response, not a grade").fetchSemanticsNodes().isNotEmpty()}
  compose.onNodeWithText("One possible response, not a grade").performScrollTo().assertExists();shot("path-model-en")
  compose.onNodeWithTag("path-choice:q1:0").performScrollTo().performClick();compose.onNodeWithText("Check supplied choices").performScrollTo().performClick()
  compose.onNodeWithTag("path-draft").performScrollTo().performTextReplacement(c.s("model")+" Updated.")
  compose.onNodeWithTag("path-reflection").performScrollTo().performTextInput("I corrected the sample scope and decision status.")
  compose.onNodeWithText("Keep revised snapshot").performScrollTo().performClick()
  compose.waitUntil(10000){saved{w->w.a("steps").getJSONObject(0).a("snapshots").length()==2}}
  val w=JSONObject(runBlocking{repo.draft(storage)}).a("steps").getJSONObject(0);Assert.assertEquals("1",w.getJSONObject("firstChoices").s("q1"));Assert.assertFalse(w.a("snapshots").getJSONObject(0).getJSONObject("help").getBoolean("model"));Assert.assertTrue(w.a("snapshots").getJSONObject(1).getJSONObject("help").getBoolean("model"))
  compose.onNodeWithText("Continue to the next work step").performScrollTo().performClick();Assert.assertEquals("",compose.onNodeWithTag("path-draft").performScrollTo().fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
 }
 @Test @Config(qualifiers="w320dp-h844dp-xhdpi") fun arabicNarrowVocabularyAndScopedReset(){
  show(ar=true);compose.onNodeWithText("اقرأ السجل المبدئي").performScrollTo().assertExists();shot("path-record-ar-320")
  compose.onNodeWithText("المفردات",substring=false).performScrollTo().performClick()
  compose.onNodeWithText("اعرض المعنى والمثال").performScrollTo().performClick();shot("path-word-ar-320")
  compose.onNodeWithText("افتكرت",substring=false).performScrollTo().performClick()
  compose.waitUntil(10000){saved{w->w.getJSONObject("cards").has("0:0")}}
  compose.onNodeWithText("امسح الخطوة دي فقط").performScrollTo().performClick();compose.onNodeWithText("إلغاء").performScrollTo().performClick();Assert.assertTrue(JSONObject(runBlocking{repo.draft(storage)}).getJSONObject("cards").has("0:0"))
 }
 @Test fun invalidRecordIsNotOverwritten(){show(raw="invalid preserved original");compose.onNodeWithTag("path-draft").performScrollTo().performTextInput("Temporary text");compose.waitForIdle();Assert.assertEquals("invalid preserved original",runBlocking{repo.draft(storage)});compose.onNodeWithText("Replace unreadable local copy").performScrollTo().performClick();compose.onNodeWithText("Cancel").performScrollTo().performClick();Assert.assertEquals("invalid preserved original",runBlocking{repo.draft(storage)})}
 @Test @Config(qualifiers="w1280dp-h900dp-mdpi") fun laterCaseLoadsWithoutAProseModel(){val s=JSONObject(javaClass.getResource("/handoff11-state-fixtures.json")!!.readText()).a("valid").getJSONObject(0);s.put("index",8);show(raw=s.toString());compose.onNodeWithText("At least two days",substring=true).performScrollTo().assertExists();shot("path-revisit-wide-en");compose.onNodeWithText("Compare model after first snapshot").assertDoesNotExist();compose.onNodeWithTag("path-draft").performScrollTo().assertExists()}
 @Test fun anonymousEditingIsDisabled(){show(owner="");compose.onNodeWithTag("path-draft").performScrollTo().assertIsNotEnabled();Assert.assertEquals("",runBlocking{repo.draft(storage)})}
}
