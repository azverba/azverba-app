package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.runner.RunWith

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SentenceCoachUiTest {
 @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
 private lateinit var repo:Repository
 private var exposed=0
 private fun show(ar:Boolean=false,locked:Boolean=false,owner:String="local-coach-A") {
  repo=Repository(ApplicationProvider.getApplicationContext())
  val model=AppModel(repo)
  // The model's own restore signs out first and then looks for a saved session; signing in
  // before it lands is signing in to something that will be wiped. Let it finish first.
  val deadline=System.currentTimeMillis()+15_000
  while(System.currentTimeMillis()<deadline&&!model.state.value.ready){
   org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(20)
  }
  Repository::class.java.getDeclaredField("owner").apply {isAccessible=true}.set(repo,owner)
  val module=JSONObject(javaClass.getResource("/sentence_coach07.json")!!.readText()).a("modules").getJSONObject(0)
  compose.setContent {QEnglishTheme(arabic=ar,dark=false) {Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
   SentenceCoach(model,AppState(ready=true,arabic=ar),module,locked) {exposed++}
  }}}
  // The workshop button stays disabled until the saved workshop has been read, and a click on a
  // disabled button does nothing. The tests wait for the button instead of racing it.
  if (!locked && owner.isNotBlank())
   try {
    compose.waitUntil(40_000) {
     runCatching {
      compose.onNodeWithText(if (ar) "افتح ورشة الجملة" else "Open sentence workshop").assertIsEnabled()
     }.isSuccess
    }
   } catch (e: Throwable) {
    throw AssertionError(
     "AWAIT-FAIL wanted=workshop-button-enabled signedIn=" + repo.signedIn + " tree=" +
      runCatching { compose.onRoot().printToString(8) }.getOrDefault("no tree"), e)
   }
 }
 private fun awaitCompareDisabled(where:String) {
  try {
   compose.waitUntil(10_000) {
    runCatching {
     compose.onNodeWithText("Compare my repair with an example").performScrollTo().assertIsNotEnabled()
    }.isSuccess
   }
  } catch (e: Throwable) {
   throw AssertionError(
    "AWAIT-FAIL wanted=compare-disabled " + where + " tree=" +
     runCatching { compose.onRoot().printToString(8) }.getOrDefault("no tree"), e,
   )
  }
 }
 private fun shot(name:String) {
  val file=File("build/screenshots07/$name.png");file.parentFile!!.mkdirs();val decor=compose.activity.window.decorView
  val bitmap=android.graphics.Bitmap.createBitmap(decor.width,decor.height,android.graphics.Bitmap.Config.ARGB_8888)
  compose.runOnIdle {decor.draw(android.graphics.Canvas(bitmap))};file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
 }
 @Test @Config(qualifiers="w320dp-h844dp-mdpi") fun workshopRendersAt320dpInTheShellShape(){
  // The app mounts every screen inside the shell's bounded page-scroll column. This mounts the
  // workshop the same way at 320dp: if it renders here, the blank screen the other narrow tests
  // hit is the test harness's own scrolling column, not the product.
  repo=Repository(ApplicationProvider.getApplicationContext())
  val model=AppModel(repo)
  // The same order the other tests in this class use, and for the same reason: the model's restore
  // runs on its own coroutine, signs out first, and clears the owner the workshop keys its saved
  // copy by. Setting the owner before that lands means the screen opens with no owner, never reads
  // the saved workshop, and leaves the button disabled for good. That is a test racing the restore,
  // not a layout that fails at 320dp.
  val deadline=System.currentTimeMillis()+15_000
  while(System.currentTimeMillis()<deadline&&!model.state.value.ready){
   org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(20)
  }
  Repository::class.java.getDeclaredField("owner").apply {isAccessible=true}.set(repo,"local-coach-A")
  val module=JSONObject(javaClass.getResource("/sentence_coach07.json")!!.readText()).a("modules").getJSONObject(0)
  compose.setContent { QEnglishTheme(arabic=false,dark=false) { Surface(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize()) {
   Column(Modifier.weight(1f).widthIn(max=1000.dp).verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(bottom=24.dp), verticalArrangement=Arrangement.spacedBy(16.dp)) {
    SentenceCoach(model,AppState(ready=true,signedIn=true),module,false) {exposed++}
   }
  } } } }
  compose.waitUntil(40_000){ runCatching { compose.onNodeWithText("Open sentence workshop").assertIsEnabled() }.isSuccess }
  compose.onNodeWithText("Open sentence workshop").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
  println("SEMANTICS-SHELL-320>>> " + compose.onRoot().printToString(6))
  shot("shell-320-after-open")
  compose.onNodeWithText("Fictional record").performScrollTo().assertExists()
 }
 @Test @Config(qualifiers="w320dp-h844dp-mdpi") fun englishWorkshopRendersOnANarrowPhone(){
  // Same narrow configuration as the Arabic test, in English: tells a product problem (nothing
  // renders on a 320dp phone) apart from a harness one (only the Arabic mount comes back empty).
  show()
  compose.onNodeWithText("Sentence workshop / guided practice").assertExists()
  compose.onNodeWithText("Open sentence workshop").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
  println("SEMANTICS-NARROW-EN-AFTER-OPEN>>> " + compose.onRoot().printToString(6))
  compose.onNodeWithText("Fictional record").performScrollTo().assertExists()
 }
 @Test fun rewriteBeforeExampleFirstChoiceRetainedAndDifferentCaseReset() {
  show();compose.onNodeWithText("Open sentence workshop").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
  // Opening a case resets the workshop on the app's own coroutine, so the compare button is still
  // enabled for a moment after the click. Asserting straight away raced that reset; waiting for the
  // condition it is actually about (no example before a checked choice) is the same assertion
  // without the race.
  awaitCompareDisabled("before any choice is checked")
  compose.onNodeWithText("Only the verb tense is wrong.").performScrollTo().performClick()
  compose.onNodeWithText("Check my choice").performScrollTo().performClick()
  compose.onNodeWithText("Review this reason and try again.").performScrollTo().assertExists()
  compose.onNodeWithText("It extends a sample result to untested covers.").performScrollTo().performClick()
  compose.onNodeWithText("Check my choice").performScrollTo().performClick()
  compose.onNodeWithText("Your English repair before the example").performScrollTo().performTextInput("Six of the 80 inspected covers had scratches. The remaining result is unknown.")
  compose.onNodeWithText("Compare my repair with an example").performScrollTo().performClick()
  compose.onNodeWithText("Example for comparison, not an automatic grade").performScrollTo().assertExists();shot("coach-example-en")
  compose.onNodeWithText("Your first checked choice needed review. A correction after help is practice, not independent success.").performScrollTo().assertExists()
  compose.runOnIdle {Assert.assertTrue(exposed>0)}
  compose.onNodeWithText("Try another case").performScrollTo().performClick()
  compose.onNodeWithText("Case 2 / 2 · not a mastery score").performScrollTo().assertExists()
  awaitCompareDisabled("after moving to case 2")
  compose.onNodeWithText("Clear this workshop only").performScrollTo().performClick()
  compose.onNodeWithText("Cancel").performScrollTo().performClick()
  compose.onNodeWithText("Case 2 / 2 · not a mastery score").assertExists()
  compose.onNodeWithText("Clear this workshop only").performScrollTo().performClick()
  compose.onNodeWithText("Clear workshop").performScrollTo().performClick()
  compose.onNodeWithText("Case 1 / 2 · not a mastery score").performScrollTo().assertExists()
 }
 @Test fun arabicWorkshopKeepsEnglishRecordAndOptionsReadable() {
  show(ar=true);compose.onNodeWithText("افتح ورشة الجملة").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
  println("SEMANTICS-COACH-AR>>> " + compose.onRoot().printToString(6))
  compose.onNodeWithText("السجل الخيالي").performScrollTo().assertExists();shot("coach-record-ar")
  compose.onNodeWithText("It extends a sample result to untested covers.").performScrollTo().performClick()
  compose.onNodeWithText("راجع اختياري").performScrollTo().performClick()
  compose.onNodeWithText("السبب ده مناسب للحالة.").performScrollTo().assertExists();shot("coach-feedback-ar")
 }
 @Test fun freshCaseGateAndAnonymousOwnerNeverShowAnExample() {
  show(locked=true);compose.onNodeWithText("In a fresh-case stage, the workshop and examples open after its first cloud draft save. You can draft locally now.").performScrollTo().assertExists()
  compose.onNodeWithText("Open sentence workshop").assertDoesNotExist();Assert.assertEquals(0,exposed);shot("coach-gate-en")
 }
 @Test fun unsignedOwnerCannotOpenAndNoAnonymousDraftIsWritten() {
  show(owner="");compose.onNodeWithText("Open sentence workshop").performScrollTo().assertIsNotEnabled()
  Assert.assertEquals("",runBlocking {repo.draft("sentencecoach07:observations:sentence-coach-1")})
 }
}
