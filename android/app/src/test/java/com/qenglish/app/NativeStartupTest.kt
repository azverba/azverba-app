package com.qenglish.app

import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Runs the real Hilt application/activity with no saved session and no account at all: the app has
 * to open into the app itself, not a sign-in screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=QEnglishApp::class,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NativeStartupTest {
 @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<MainActivity>()
 @Test fun freshRealApplicationOpensIntoTheAppWithoutAnAccount() {
  throughLaunchHold(compose)
  compose.awaitCondition(30000) {
   org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(200,java.util.concurrent.TimeUnit.MILLISECONDS)
   compose.onAllNodesWithText("Skip tour").fetchSemanticsNodes().isNotEmpty() ||
    compose.onAllNodesWithTag("today-decision").fetchSemanticsNodes().isNotEmpty()
  }
  assertEquals("com.qenglish.work",compose.activity.packageName)
  // In a shared test JVM an earlier class may already have marked the tour seen.
  if (compose.onAllNodesWithText("Skip tour").fetchSemanticsNodes().isNotEmpty()) {
   compose.onNodeWithText("Skip tour").performClick()
  }
  // No account step anywhere: the app is already open on Today.
  compose.onNodeWithTag("today-decision").assertExists()
  assertTrue(compose.onAllNodesWithTag("login-portrait").fetchSemanticsNodes().isEmpty())
  assertTrue(compose.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isEmpty())
  assertFalse(compose.activity.isFinishing)
  shot("signed-out-first-run")
 }
 private fun shot(name:String){
  val v=compose.activity.window.decorView
  val im=android.graphics.Bitmap.createBitmap(v.width,v.height,android.graphics.Bitmap.Config.ARGB_8888);compose.runOnIdle{v.draw(android.graphics.Canvas(im))}
  val f=java.io.File("build/screenshots-signedout/native-startup-$name.png");f.parentFile?.mkdirs();f.outputStream().use{im.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
 }
}
