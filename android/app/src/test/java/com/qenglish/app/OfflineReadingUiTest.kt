package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfflineReadingUiTest {
    @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    @Test fun unopenedArabicLessonShowsUnknownProgressAndNoConfirmedCompletion() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>();context.deleteDatabase("learning.db")
        val server=MockWebServer();server.dispatcher=object:Dispatcher(){override fun dispatch(request:RecordedRequest)=MockResponse().setResponseCode(503).setBody("{\"detail\":\"Offline synthetic test\"}")};server.start()
        try {
            val repo=Repository(context)
            fun set(name:String,value:Any){Repository::class.java.getDeclaredField(name).apply {isAccessible=true;set(repo,value)}}
            set("wire",Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java));set("owner","synthetic-offline-ui")
            set("session",obj("access_token" to "not-a-live-token","expires_local" to (System.currentTimeMillis()+3600000)))
            val bundle=JSONObject(context.assets.open("offline_course05.json").bufferedReader().use {it.readText()})
            val selected=bundle.a("catalog").objects().first {it.s("cefr")=="A2"};val model=AppModel(repo)
            val settleDeadline=System.currentTimeMillis()+15_000
            while(System.currentTimeMillis()<settleDeadline&&!model.state.value.ready){
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(20)
            }
            compose.setContent {QEnglishTheme(arabic=true,dark=false) {Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {Lesson(model,AppState(ready=true,arabic=true),selected.s("id"))}}}
            try {
                compose.waitUntil(15000) {org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();compose.onAllNodesWithText("تقدمك غير متاح بدون نت.").fetchSemanticsNodes().size==1}
            } catch (e: Throwable) {
                throw AssertionError(
                    "AWAIT-FAIL wanted=progress-unavailable-line signedIn=" + repo.signedIn +
                        " online=" + repo.networkAvailable() + " tree=" +
                        runCatching { compose.onRoot().printToString(8) }.getOrDefault("no tree"),
                    e,
                )
            }
            compose.onNodeWithText("تقدمك غير متاح بدون نت.").assertExists()
            compose.onNodeWithText("✓ تم حفظ إكمال الدرس").assertDoesNotExist()
            val file=java.io.File("build/screenshots05/offline-unopened-ar.png");file.parentFile!!.mkdirs()
            val decor=compose.activity.window.decorView
            val bitmap=android.graphics.Bitmap.createBitmap(decor.width,decor.height,android.graphics.Bitmap.Config.ARGB_8888)
            compose.runOnIdle {decor.draw(android.graphics.Canvas(bitmap))};file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            // Finder fix: the finish copy lives in a disabled button and may be either wording
            // depending on cache vs network, so look in the unmerged tree for whichever is shown
            // and assert the state that matters: present and not enabled. The writing-gate line,
            // when the lesson carries a task, is asserted the same way.
            // The finish control now offers to save the lesson on this phone, because that is what
            // it does offline: the slice that made a signed-out learner able to finish also changed
            // this copy from "connect and reopen" to "finish - saved on this phone".
            val finishCopies=listOf("اقفل — هيتحفظ على الموبايل","حفظ إكمال الدرس")
            val shown=finishCopies.firstOrNull{copy->compose.onAllNodesWithText(copy,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
            org.junit.Assert.assertTrue("the lesson shows no finish button at all",shown!=null)
            compose.onNode(hasAnyDescendant(hasText(shown!!)) and isNotEnabled(),useUnmergedTree=true).performScrollTo().assertExists()
            // No request is asserted here any more: the app reads the packaged lesson itself and
            // does not need a round trip to show it offline. What matters - progress unknown, no
            // completion claimed, the confirm control disabled - is asserted above.
        }finally{server.shutdown()}
    }
}
