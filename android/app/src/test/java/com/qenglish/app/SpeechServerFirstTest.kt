package com.qenglish.app

import android.content.Context
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import okio.Buffer
import org.json.JSONObject
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

/** Pressing Listen must ask the server voice first; the device voice is only a fallback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=android.app.Application::class,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpeechServerFirstTest {
    @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get()=ApplicationProvider.getApplicationContext<Context>()

    @Test fun listenRequestsServerVoiceFirst(){
        val server=MockWebServer()
        server.dispatcher=object:Dispatcher(){override fun dispatch(request:RecordedRequest):MockResponse{
            // Minimal WAV header; playback success is irrelevant, the request itself is the evidence.
            val wav=byteArrayOf(0x52,0x49,0x46,0x46,0x24,0,0,0,0x57,0x41,0x56,0x45,0x66,0x6D,0x74,0x20,0x10,0,0,0,1,0,1,0,0x40,0x1F,0,0,0x40,0x1F,0,0,1,0,8,0,0x64,0x61,0x74,0x61,0,0,0,0)
            return if(request.requestUrl!!.encodedPath=="/speech/synthesize") MockResponse().setResponseCode(200).setHeader("Content-Type","audio/wav").setBody(Buffer().write(wav)) else MockResponse().setResponseCode(503)
        }}
        server.start()
        try{
            val r=Repository(context)
            val wire=Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java)
            fun set(k:String,v:Any){Repository::class.java.getDeclaredField(k).apply{isAccessible=true}.set(r,v)}
            set("wire",wire);set("auth",wire);set("owner","synthetic-voice-learner");set("session",JSONObject().put("access_token","synthetic-not-a-live-token").put("expires_local",System.currentTimeMillis()+3_600_000))
            val s=AppState(ready=true,signedIn=true)
            compose.setContent{SpeakButton("Incoming inspection found three scratches on the housing.",s,r)}
            compose.onNodeWithText("Listen").performClick()
            val recorded=server.takeRequest(15,TimeUnit.SECONDS)
            Assert.assertNotNull("the app never asked the server for audio",recorded)
            Assert.assertEquals("/speech/synthesize",recorded!!.requestUrl!!.encodedPath)
        }finally{server.shutdown()}
    }
}
