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
class FailureAnalysisUiTest {
 @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
 private lateinit var repo:Repository
 private val pack=JSONObject(javaClass.getResource("/failure_analysis08.json")!!.readText())
 private val storage="failure08:${FailureAnalysisState.VERSION}"
 private fun show(ar:Boolean=false,owner:String="local-fa-${UUID.randomUUID()}",raw:String=""){
  repo=Repository(ApplicationProvider.getApplicationContext())
  val model=AppModel(repo)
  // Opening the model restores the session on its own coroutine, which resets the owner to this
  // device's local profile id. The owner and the seeded record are set only after that has landed;
  // otherwise the screen reads another owner's records and saves a fresh state over nothing.
  runBlocking{val deadline=System.currentTimeMillis()+10_000
   while(!model.state.value.ready&&System.currentTimeMillis()<deadline){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(20)}}
  Repository::class.java.getDeclaredField("owner").apply{isAccessible=true}.set(repo,owner)
  if(raw.isNotBlank())runBlocking{repo.draft(storage,raw)}
  compose.setContent{QEnglishTheme(arabic=ar,dark=false){Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)){FailureAnalysis(model,AppState(ready=true,arabic=ar))}}}
 }
 private fun shot(name:String){val file=File("build/screenshots08/$name.png");file.parentFile!!.mkdirs();val decor=compose.activity.window.decorView;val bitmap=android.graphics.Bitmap.createBitmap(decor.width,decor.height,android.graphics.Bitmap.Config.ARGB_8888);compose.runOnIdle{decor.draw(android.graphics.Canvas(bitmap))};file.outputStream().use{bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 @Test fun originalWritingThenModelRevisionAndTransferKeepFirstSnapshot(){
  show();compose.onNodeWithText("Compare the writing model after your first snapshot").performScrollTo().assertIsNotEnabled()
  compose.onNodeWithText("Open transcript / accessible text path").performScrollTo().performClick()
  // The label flips on the next recomposition, not on the click. Asserting it on the same line worked
  // on an idle machine and failed once in a chunked run (line 45), where 112 other classes have just
  // been through the same runner. Wait for the node, then assert it exactly as before.
  compose.waitUntil(10_000){compose.onAllNodesWithText("Hide transcript").fetchSemanticsNodes().isNotEmpty()}
  compose.onNodeWithText("Hide transcript").assertExists();shot("failure-transcript-en")
  val case=pack.getJSONObject("worked_case")
  case.a("questions").objects().forEach{q->compose.onNodeWithTag("failure-choice:${q.s("id")}:${q.s("correct_option")}").performScrollTo().performClick()}
  compose.onNodeWithText("Check these supplied choices").performScrollTo().performClick()
  compose.onNodeWithTag("failure-draft").performScrollTo().performTextInput(case.s("model"))
  compose.onNodeWithText("Keep the first local snapshot").performScrollTo().performClick()
  compose.onNodeWithText("Compare the writing model after your first snapshot").performScrollTo().performClick()
  // The panel appears on the next recomposition, not on the click.
  compose.waitUntil(10_000){compose.onAllNodesWithText("One possible response, not a writing grade").fetchSemanticsNodes().isNotEmpty()}
  compose.onNodeWithText("One possible response, not a writing grade").performScrollTo().assertExists();shot("failure-model-en")
  compose.onNodeWithTag("failure-draft").performScrollTo().performTextReplacement(case.s("model").replace("initially checked","first examined"))
  compose.onNodeWithTag("failure-reflection").performScrollTo().performTextInput("I preserved the distinct units and retest scope.")
  compose.onNodeWithText("Keep a revised local snapshot").performScrollTo().performClick()
  // The revised snapshot is written by the screen's own LaunchedEffect, not by the click, so the wait
  // has to let the composition and the main looper run between reads. Waiting on a fixed deadline
  // without idling them reported a Compose timeout instead of the state it actually found.
  var snapshotCount=-1
  val savedDeadline=System.currentTimeMillis()+30_000
  while(System.currentTimeMillis()<savedDeadline){
   org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();compose.waitForIdle()
   snapshotCount=runCatching{JSONObject(runBlocking{repo.draft(storage)}).a("cases").getJSONObject(0).a("snapshots").length()}.getOrDefault(-1)
   if(snapshotCount==2)break
   Thread.sleep(20)
  }
  Assert.assertEquals("the revised local snapshot was never saved: expected 2 snapshots in $storage, found $snapshotCount",2L,snapshotCount.toLong())
  val saved=JSONObject(runBlocking{repo.draft(storage)}).a("cases").getJSONObject(0).a("snapshots")
  Assert.assertFalse(saved.getJSONObject(0).getJSONObject("help").getBoolean("model"));Assert.assertTrue(saved.getJSONObject(1).getJSONObject("help").getBoolean("model"));Assert.assertTrue(saved.getJSONObject(0).getJSONObject("help").getBoolean("transcript"))
  compose.onNodeWithText("Apply it to a different record").performScrollTo().performClick()
  compose.onNodeWithText("FA-D28").assertExists();Assert.assertEquals("",compose.onNodeWithTag("failure-draft").performScrollTo().fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
  compose.onNodeWithText("Compare the writing model after your first snapshot").assertDoesNotExist()
 }
 @Test @Config(qualifiers="w320dp-h844dp-xhdpi") fun arabicRecordTranscriptAndScopedResetCancel(){
  show(ar=true);compose.onNodeWithText("01 / اقرأ السجل المبدئي").performScrollTo().assertExists();shot("failure-record-ar")
  compose.onNodeWithText("افتح النص / مسار بديل للصوت").performScrollTo().performClick()
  // Same toggle as the English test above, same next-frame assertion. Wait for the label, then assert.
  compose.waitUntil(10_000){compose.onAllNodesWithText("اخفي النص").fetchSemanticsNodes().isNotEmpty()}
  compose.onNodeWithText("اخفي النص").assertExists();shot("failure-transcript-ar")
  compose.onNodeWithText("امسح الحالة دي فقط").performScrollTo().performClick();compose.onNodeWithText("إلغاء").performScrollTo().performClick()
  Assert.assertTrue(JSONObject(runBlocking{repo.draft(storage)}).a("cases").getJSONObject(0).getBoolean("transcript"))
 }
 @Test fun invalidSavedCopyIsNotOverwritten(){
  show(raw="unreadable original")
  compose.onNodeWithText("Start a new local copy").performScrollTo().assertExists()
  compose.onNodeWithTag("failure-draft").performScrollTo().performTextInput("Temporary wording must not replace the invalid saved copy.")
  compose.waitForIdle();Assert.assertEquals("unreadable original",runBlocking{repo.draft(storage)})
  compose.onNodeWithText("Start a new local copy").performScrollTo().performClick();compose.onNodeWithText("Cancel").performScrollTo().performClick();Assert.assertEquals("unreadable original",runBlocking{repo.draft(storage)})
 }
 @Test @Config(qualifiers="w1280dp-h900dp-mdpi") fun wideEnglishLayout(){
  show();compose.onNodeWithText("01 / Read the preliminary record").performScrollTo().assertExists();shot("failure-record-wide-en")
  compose.onNodeWithText("Open transcript / accessible text path").performScrollTo().performClick();shot("failure-transcript-wide-en")
 }
 @Test fun anonymousOwnerCannotEditOrPersist(){
  show(owner="");compose.onNodeWithTag("failure-draft").performScrollTo().assertIsNotEnabled();Assert.assertEquals("",runBlocking{repo.draft(storage)})
 }
}
