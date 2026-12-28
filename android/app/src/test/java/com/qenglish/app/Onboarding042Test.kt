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
class Onboarding042Test(private val ar:Boolean){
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
        val f=File("build/screenshots042/native-onboarding-$name-${if(ar)"ar" else "en"}.png");f.parentFile?.mkdirs();f.outputStream().use{im.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun skipPersistsAcrossCompositionRestart(){
        val r=repo();val m=AppModel(r);val generation=mutableIntStateOf(0)
        compose.setContent{key(generation.intValue){QEnglish(m)}};ready(m)
        compose.onNodeWithText(if(ar)"إنجليزي ينفعك في شغلك." else "English you can put to work.").assertExists()
        compose.onNodeWithText(if(ar)"تخطي المقدمة" else "Skip tour").performClick()
        Assert.assertTrue(WelcomePrefs.seen(context));// There is no login gate: skipping the tour lands in the app itself.
        compose.waitUntil(5_000){compose.onAllNodesWithTag("home-portrait").fetchSemanticsNodes().isNotEmpty()};shot("skipped")
        compose.runOnIdle{generation.intValue++};compose.waitForIdle()
        compose.onNodeWithText(if(ar)"تخطي المقدمة" else "Skip tour").assertDoesNotExist()
        compose.waitUntil(5_000){compose.onAllNodesWithTag("home-portrait").fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun completeBackAndSignOutKeepDeviceIntroductionSeen(){
        val r=repo();val m=AppModel(r);compose.setContent{QEnglish(m)};ready(m)
        compose.onNodeWithText(if(ar)"التالي" else "Continue").performClick()
        compose.onNodeWithText(if(ar)"السابق" else "Back").performClick()
        compose.onNodeWithText(if(ar)"إنجليزي ينفعك في شغلك." else "English you can put to work.").assertExists()
        repeat(2){compose.onNodeWithText(if(ar)"التالي" else "Continue").performClick()}
        compose.onNodeWithText(if(ar)"يلا نبدأ" else "Get started").performClick()
        Assert.assertTrue(WelcomePrefs.seen(context))
        runBlocking{r.logout()}
        Assert.assertTrue("Welcome belongs to this device, not the account cache",WelcomePrefs.seen(context))
    }
    @Test fun existingSignedInLearnerSeesNewIdentityOnceAndCanReplayFromSettings(){
        val f=JSONObject(javaClass.getResource("/fixtures042.json")!!.readText());val server=MockWebServer()
        server.dispatcher=object:Dispatcher(){override fun dispatch(request:RecordedRequest):MockResponse{val x=f.getJSONObject("get").optJSONObject(request.requestUrl!!.encodedPath);return if(x==null)MockResponse().setResponseCode(503)else MockResponse().setResponseCode(x.getInt("status")).setHeader("Content-Type","application/json").setBody(x.get("body").toString())}}
        server.start()
        try{
            val r=repo();val wire=Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
            fun set(k:String,v:Any){Repository::class.java.getDeclaredField(k).apply{isAccessible=true}.set(r,v)}
            set("wire",wire);set("auth",wire);set("owner","synthetic-root-visual-learner");set("session",JSONObject().put("access_token","synthetic-not-a-live-token").put("expires_local",System.currentTimeMillis()+3_600_000))
            // An old onboarding completion must not hide the new creator identity.
            context.getSharedPreferences("qenglish-welcome",Context.MODE_PRIVATE).edit().putBoolean("welcome_v1",true).commit()
            val m=AppModel(r);val generation=mutableIntStateOf(0)
            compose.setContent{key(generation.intValue){QEnglish(m)}};ready(m)
            compose.onNodeWithText(if(ar)"أهلاً بيك، أنا عبدالعزيز عمرو." else "Welcome, I'm Abdelaziz Amr.").assertExists();shot("existing-user-new-identity")
            compose.onNodeWithText(if(ar)"تخطي المقدمة" else "Skip tour").performClick()
            Assert.assertTrue(WelcomePrefs.seen(context))
            Assert.assertTrue(context.getSharedPreferences("qenglish-welcome",Context.MODE_PRIVATE).getBoolean("welcome_v1",false))
            compose.runOnIdle{generation.intValue++};compose.waitForIdle()
            compose.onNodeWithText(if(ar)"تخطي المقدمة" else "Skip tour").assertDoesNotExist()
            compose.waitUntil(5_000){compose.onAllNodesWithContentDescription(if(ar)"حسابك والإعدادات" else "Account and settings").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithContentDescription(if(ar)"حسابك والإعدادات" else "Account and settings").performClick();ready(m)
            compose.onNodeWithText(if(ar)"شوف المقدمة تاني" else "Replay welcome tour").performScrollTo().performClick()
            compose.onNodeWithText(if(ar)"إنجليزي ينفعك في شغلك." else "English you can put to work.").assertExists();shot("settings-replay")
            compose.onNodeWithText(if(ar)"تخطي المقدمة" else "Skip tour").performClick()
            compose.onNodeWithText(if(ar)"ظبّطه على راحتك" else "Make it yours").assertExists()
        }finally{server.shutdown()}
    }
}
