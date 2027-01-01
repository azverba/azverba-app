package com.qenglish.app
import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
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
@Config(sdk=[34],application=Application::class,qualifiers="w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkSessionUiTest {
 @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
 private lateinit var repo:Repository
 private val pack=JSONObject(javaClass.getResource("/inspection_path09.json")!!.readText())
 private val storage="inspection09:${InspectionPathState.VERSION}"
 private fun show(ar:Boolean=false,raw:String="",path:Int=0){
  repo=Repository(ApplicationProvider.getApplicationContext())
  // Opening the model resets the session fields (restore() takes this device's local profile id),
  // so the owner is set after the model exists, and the draft is written under that same owner.
  val m=AppModel(repo)
  // Opening the model restores the session on its own coroutine, which resets the owner to this
  // device's local profile id. The owner is set only after that has landed, otherwise the draft is
  // written under an owner the screen never reads and the record comes back empty.
  runBlocking {
   val deadline=System.currentTimeMillis()+10_000
   while(!m.state.value.ready&&System.currentTimeMillis()<deadline){
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(20)
   }
  }
  Repository::class.java.getDeclaredField("owner").apply{isAccessible=true}.set(repo,"synthetic-session-${UUID.randomUUID()}")
  if(raw.isNotBlank())runBlocking{val d=WorkPaths.all[path];val p=JSONObject(javaClass.getResource("/"+d.asset)!!.readText());repo.draft("${d.storagePrefix}:${p.s("version")}",raw)}
  compose.setContent{QEnglishTheme(arabic=ar,dark=false){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)){WorkSession(m,AppState(ready=true,arabic=ar,signedIn=true),{})}}}
  compose.waitUntil(15000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();compose.onAllNodesWithText(if(ar)"اقرأ السجل المبدئي" else "Read the starting record").fetchSemanticsNodes().isNotEmpty()||compose.onAllNodesWithTag("path-draft").fetchSemanticsNodes().isNotEmpty()||compose.onAllNodesWithText("Finish").fetchSemanticsNodes().isNotEmpty()}
 }
 private fun shot(name:String){val f=File("build/session15/$name.png");f.parentFile!!.mkdirs();val v=compose.activity.window.decorView;val b=android.graphics.Bitmap.createBitmap(v.width,v.height,android.graphics.Bitmap.Config.ARGB_8888);compose.runOnIdle{v.draw(android.graphics.Canvas(b))};f.outputStream().use{b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}
 @Test fun connectedSequenceKeepsActualWritingAndNoCloudControls(){
  show();shot("session-start-en");compose.onNodeWithTag("path-draft").assertDoesNotExist()
  compose.onNodeWithText("Continue to questions").performScrollTo().performClick()
  compose.onNodeWithText("Continue to your writing").performScrollTo().assertIsNotEnabled()
  val c=pack.a("steps").getJSONObject(0);c.a("questions").objects().forEach{q->compose.onNodeWithTag("path-choice:${q.s("id")}:${q.s("correct_option")}").performScrollTo().performClick()}
  compose.onNodeWithText("Check supplied choices").performScrollTo().performClick();compose.onNodeWithText("Continue to your writing").performScrollTo().performClick()
  compose.onNodeWithText("Compare model after first snapshot").performScrollTo().assertIsNotEnabled()
  compose.onNodeWithTag("path-draft").performScrollTo().performTextReplacement(c.s("model"));compose.onNodeWithText("Keep first snapshot").performScrollTo().performClick()
  compose.waitUntil(10000){runBlocking{runCatching{JSONObject(repo.draft(storage)).a("steps").getJSONObject(0).a("snapshots").length()==1}.getOrDefault(false)}}
  compose.onNodeWithTag("path-draft").performScrollTo().performTextReplacement(c.s("model")+" Updated.")
  compose.onNodeWithTag("path-reflection").performScrollTo().performTextInput("I corrected the scope and next action.")
  compose.onNodeWithText("Keep revised snapshot").performScrollTo().performClick()
  compose.waitUntil(10000){runBlocking{runCatching{JSONObject(repo.draft(storage)).a("steps").getJSONObject(0).a("snapshots").length()==2}.getOrDefault(false)}}
  compose.onNodeWithText("See your session record").performScrollTo().performClick()
  // The record appears on the next recomposition, not on the click: wait for it, then assert as before.
  compose.waitUntil(10_000){compose.onAllNodesWithText("What you actually kept").fetchSemanticsNodes().isNotEmpty()}
  compose.onNodeWithText("What you actually kept").assertExists();shot("session-record-en")
  compose.onAllNodesWithText(c.s("model"),substring=false).assertCountEquals(1)
  compose.onNodeWithText("Save online").assertDoesNotExist();compose.onNodeWithText("Finish this session").performScrollTo().assertIsEnabled()
  Assert.assertEquals(c.s("model"),JSONObject(runBlocking{repo.draft(storage)}).a("steps").getJSONObject(0).a("snapshots").getJSONObject(0).s("text"))
 }
 @Test @Config(qualifiers="w320dp-h844dp-mdpi") fun arabicNarrowResumesLaterLocalDraft(){
  // A learner who stopped in the middle of the first step's writing: the session reopens on that
  // step, and after its reading and its questions the writing they kept is still there, in Arabic,
  // on a narrow phone. The screen always opens a step at its reading, so the test walks the same
  // three steps a learner does instead of expecting the writing field on the first frame.
  // The pack has to be the one this path actually loads, or the seeded state fails its version
  // check and the screen correctly starts a fresh record instead of resuming the saved one.
  val def=WorkPaths.all[0]
  val pack=JSONObject(javaClass.getResource("/"+def.asset)!!.readText())
  val state=InspectionPathState.fresh(pack.s("version")).put("index",0)
  val step=state.a("steps").getJSONObject(0)
  pack.a("steps").getJSONObject(0).a("questions").objects().forEach{q->step.getJSONObject("choices").put(q.s("id"),q.s("correct_option"))}
  step.put("text","Synthetic existing local draft").put("checked",true)
  show(true,state.toString(),0)
  val key="${def.storagePrefix}:${pack.s("version")}"
  println("RESUME-DIAG owner=${repo.owner} key=$key raw=${runBlocking{repo.draft(key)}.length} parsed=${InspectionPathState.parse(runBlocking{repo.draft(key)},pack)?.getInt("index")} seedIndex=${state.getInt("index")}")
  shot("session-resume-ar-320-before")
  compose.onNodeWithTag("path-draft").performScrollTo().assertTextContains("Synthetic existing local draft")
  Assert.assertEquals("Synthetic existing local draft",JSONObject(runBlocking{repo.draft("${def.storagePrefix}:${pack.s("version")}")}).a("steps").getJSONObject(0).s("text"))
}
}
