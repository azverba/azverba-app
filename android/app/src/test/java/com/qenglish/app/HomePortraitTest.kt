package com.qenglish.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomePortraitTest(private val ar:Boolean){
    companion object {@JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="arabic={0}")fun cases()=listOf(arrayOf<Any>(false),arrayOf<Any>(true))}
    @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private fun repo():Repository {
        context.getSharedPreferences("qenglish-welcome",Context.MODE_PRIVATE).edit().clear().commit()
        return Repository(context).also{runBlocking{it.saveSetting("language",if(ar)"ar" else "en")}}
    }
    private fun ready(m:AppModel){compose.waitUntil(10_000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();m.state.value.ready&&!m.state.value.busy};throughLaunchHold(compose);repeat(8){Thread.sleep(40);compose.waitForIdle()}}
    private fun shot(name:String){
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val v=if(dialog?.isShowing==true)dialog.window!!.decorView else compose.activity.window.decorView
        val im=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);compose.runOnIdle{v.draw(Canvas(im))}
        val f=File("build/screenshots-home-portrait/native-onboarding-$name-${if(ar)"ar" else "en"}.png");f.parentFile?.mkdirs();f.outputStream().use{im.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun launchScreenCentersPortrait(){
        compose.setContent{QEnglishTheme(dark=false,arabic=ar){Launch(AppState(arabic=ar))}}
        compose.onNodeWithTag("launch-portrait").assertExists().assertIsDisplayed()
        compose.onNodeWithTag("launch-intro").assertExists().assertIsDisplayed()
        compose.onNodeWithText(if(ar)"عملت المساحة دي عشان الإنجليزي يبقى جزء من شغلك." else "I built this space to help you put English to work.").assertIsDisplayed()
        shot("launch")
    }
    @Test fun portraitStaysPinnedOnTodayAndFollowsNavigation(){
        val f=JSONObject(javaClass.getResource("/fixtures042.json")!!.readText());val server=MockWebServer()
        server.dispatcher=object:Dispatcher(){override fun dispatch(request:RecordedRequest):MockResponse{val x=f.getJSONObject("get").optJSONObject(request.requestUrl!!.encodedPath);return if(x==null)MockResponse().setResponseCode(503)else MockResponse().setResponseCode(x.getInt("status")).setHeader("Content-Type","application/json").setBody(x.get("body").toString())}}
        server.start()
        try{
            val r=repo();val wire=Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
            fun set(k:String,v:Any){Repository::class.java.getDeclaredField(k).apply{isAccessible=true}.set(r,v)}
            set("wire",wire);set("auth",wire);set("owner","synthetic-root-visual-learner");set("session",JSONObject().put("access_token","synthetic-not-a-live-token").put("expires_local",System.currentTimeMillis()+3_600_000))
            WelcomePrefs.finish(context)
            val m=AppModel(r);compose.setContent{QEnglish(m)};ready(m)
            compose.onNodeWithTag("home-portrait").assertExists().assertIsDisplayed();compose.onNodeWithTag("launch-portrait").assertDoesNotExist();shot("today-top")
            compose.onNodeWithTag("page-scroll").performTouchInput{swipeUp()};compose.waitForIdle()
            compose.onNodeWithTag("home-portrait").assertIsDisplayed();compose.onNodeWithTag("launch-portrait").assertDoesNotExist();shot("today-scrolled")
            compose.onNodeWithContentDescription(if(ar)"حسابك والإعدادات" else "Account and settings").performClick();ready(m)
            shot("settings-debug")
            compose.onNodeWithTag("home-portrait").assertDoesNotExist()
            compose.onNodeWithTag("nav-portrait").assertExists().assertIsDisplayed();compose.onNodeWithTag("launch-portrait").assertDoesNotExist();shot("settings")
            compose.onNodeWithText(if(ar)"تعلّم" else "Learn").performClick();ready(m)
            compose.onNodeWithTag("nav-portrait").assertExists().assertIsDisplayed();compose.onNodeWithTag("launch-portrait").assertDoesNotExist();shot("learn")
            compose.onNodeWithText(if(ar)"تقدّمك" else "Progress").performClick();ready(m)
            compose.onNodeWithTag("growth-tree").assertExists();shot("progress")
            compose.onNodeWithText(if(ar)"اليوم" else "Today").performClick();ready(m)
            compose.onNodeWithText(if(ar)"المزيد النهارده" else "More for today").performClick();ready(m)
            shot("today-more")
        }finally{server.shutdown()}
    }
}
