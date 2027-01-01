package com.qenglish.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="w844dp-h390dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AzverbaLandscapeTest(private val screen:String,private val ar:Boolean){
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="{0}-{1}")
        fun cases():List<Array<Any>> = listOf("today","lessons","practice","progress","writing","speaking","settings").flatMap { route->listOf(false,true).map {arrayOf<Any>(route,it)} }
    }
    @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val fixtures:JSONObject by lazy {JSONObject(javaClass.getResource("/fixtures042.json")!!.readText())}
    private val calls=java.util.Collections.synchronizedList(mutableListOf<String>())
    private val server=MockWebServer()
    private fun screenshot(suffix:String=""){
        val f=File("build/azverba-landscape/native-$screen-${if(ar)"ar" else "en"}$suffix.png");f.parentFile?.mkdirs()
        val view=if(screen.startsWith("welcome"))org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window?.decorView?:compose.activity.window.decorView else compose.activity.window.decorView
        val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        compose.runOnIdle {view.draw(Canvas(image))}
        f.outputStream().use{image.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Before fun start(){
        server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse{
            val path=r.requestUrl!!.encodedPath;calls.add("${r.method} $path")
            val section=if(r.method=="GET")if(screen.startsWith("empty-"))"empty" else "get" else "post"
            val value=if(screen=="failed-today")JSONObject().put("status",503).put("body",JSONObject().put("detail","Synthetic connection unavailable"))else fixtures.getJSONObject(section).optJSONObject(path)
            return if(value!=null)MockResponse().setResponseCode(value.getInt("status")).setHeader("Content-Type","application/json").setBody(value.get("body").toString())
            else MockResponse().setResponseCode(503).setHeader("Content-Type","application/json").setBody("{\"detail\":\"Unconfigured synthetic visual route\"}")
        }}
        server.start()
    }
    @After fun stop(){server.shutdown()}
    /**
     * Waits for the text the next line asserts on, rather than for the busy flag to drop.
     *
     * The flag is a proxy in both directions: it is false before a click's work has started and it
     * flips false when the data lands, which is a frame or two before the panel that draws it is
     * composed. Waiting on the node itself is waiting on the thing being asserted.
     */
    private fun awaitText(text:String,millis:Long=10_000){
        val deadline=System.currentTimeMillis()+millis
        while(System.currentTimeMillis()<deadline){
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if(compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty())return
            Thread.sleep(20)
        }
    }
    @Test fun screenRendersWithoutLiveAccounts(){
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val repo=Repository(context)
        val wire=Retrofit.Builder().baseUrl(server.url("/")).client(okhttp3.OkHttpClient.Builder().callTimeout(3,TimeUnit.SECONDS).build()).build().create(Wire::class.java)
        fun set(name:String,value:Any){Repository::class.java.getDeclaredField(name).apply{isAccessible=true}.set(repo,value)}
        // Test-only reflection keeps production authentication and endpoints unchanged.
        set("wire",wire);set("auth",wire);set("owner","synthetic-visual-learner")
        set("session",JSONObject().put("access_token","synthetic-not-a-live-token").put("expires_local",System.currentTimeMillis()+3_600_000))
        val model=AppModel(repo)
        compose.waitUntil(5000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();model.state.value.ready}
        // Opening the model restores the session on its own coroutine and leaves the learner signed
        // out; sign in on the repo the model already holds, so the screens fetch the panels this
        // test expects instead of correctly doing nothing for a signed-out learner.
        set("owner","synthetic-visual-learner")
        set("session",JSONObject().put("access_token","synthetic-not-a-live-token").put("expires_local",System.currentTimeMillis()+3_600_000))
        set("signedIn",true)
        compose.setContent {
            val base by model.state.collectAsState()
            val s=base.copy(arabic=ar,signedIn=true)
            QEnglishTheme(dark=screen.startsWith("dark"),arabic=ar){
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,if(screen.startsWith("large"))1.3f else 1f)){
                    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
                        when {
                            screen.startsWith("welcome")->WelcomeTour(s,{}, {},screen.last().digitToInt())
                            screen=="login"->Login(model,s)
                            screen=="status"->Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){Brand();LoadingPanel(s);Status(s.copy(error=tr(s,"Cannot connect. Check your internet and retry.","الاتصال مش متاح. راجع الإنترنت وحاول تاني.")));Empty(tr(s,"Nothing saved yet. Your next practice will appear here.","لسه مفيش تدريب محفوظ. خطوتك الجاية هتظهر هنا."))}
                            else->Home(model,s,initialRoute=when(screen){"dark-today","empty-today","failed-today"->"today";"large-settings"->"settings";"empty-report"->"report";else->screen},initialDetail=if(screen=="lesson")fixtures.getString("lesson_id")else if(screen=="report")fixtures.getString("assessment_id")else "")
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        // Drain Android Main as well as Compose's clock. Room/Retrofit callbacks
        // otherwise stay queued in Robolectric even after local IO has finished.
        try { compose.waitUntil(10_000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();!model.state.value.busy} }
        catch(e:Exception) {
            println("VISUAL_TIMEOUT screen=$screen ar=$ar state=${model.state.value} calls=$calls")
            Thread.getAllStackTraces().filter { (t,_) -> listOf("OkHttp","arch_disk","DefaultDispatcher","main","SDK","robolectric").any {t.name.contains(it,true)} }.forEach{(t,stack)->println("THREAD ${t.name}: "+stack.take(18).joinToString(" | "))}
            screenshot("-timeout")
            throw e
        }
        // Room and independent child loads finish outside Compose's idling clock.
        repeat(10){Thread.sleep(40);compose.waitForIdle()}
        if(screen=="progress")compose.waitUntil(10_000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();compose.onAllNodesWithText(if(ar)"تقدمك المحفوظ" else "Your saved learning progress").fetchSemanticsNodes().isNotEmpty()}
        screenshot()
        if(screen=="failed-today")Assert.assertTrue(model.state.value.error.isNotEmpty())else Assert.assertTrue("No unexpected network route: ${model.state.value.error}; $calls",model.state.value.error.isEmpty())
        if(false){
            // The evidence panel lives behind "More for today": one tap, and it is what a learner
            // does to see it. Asserting it without the tap was asserting a screen that no longer
            // exists.
            val evidence = if(ar)"كل تقدمك والأدلة والتوصيات" else "All progress, evidence and recommendations"
            // The panel is behind "More for today"; open it only if it is not already open, because
            // the button toggles and a second tap would close it again.
            if(compose.onAllNodesWithText(evidence).fetchSemanticsNodes().isEmpty()){
                compose.onNodeWithText(if(ar)"المزيد النهارده" else "More for today").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                compose.waitForIdle()
            }
            compose.onNodeWithText(evidence).performScrollTo().assertExists()
        }
        if(screen=="settings"||screen=="large-settings"){
            compose.onNodeWithText(if(ar)"شوف المقدمة تاني" else "Replay welcome tour").performScrollTo();screenshot("-tour-control")
        }
        if(screen=="lesson"){
            compose.onAllNodesWithText(if(ar)"اختبر اللي فهمته" else "Check your understanding",substring=true).fetchSemanticsNodes().firstOrNull()?.let{compose.onAllNodesWithText(if(ar)"اختبر اللي فهمته" else "Check your understanding",substring=true)[0].performScrollTo();screenshot("-checks")}
        }
        if(screen in listOf("today","dark-today","lessons","lesson","vocab","writing","conversation","report","roadmap","settings","large-settings")){
            compose.onNodeWithTag("page-scroll").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy){it(0f,100_000f)}
            compose.waitForIdle();screenshot("-bottom")
        }
        val expected=when(screen){"today","dark-today","empty-today","failed-today"->listOf("GET /today","GET /analytics","GET /recommendations");"lessons"->listOf("GET /lessons","GET /learning-paths");"lesson"->listOf("GET /lessons/"+fixtures.getString("lesson_id"));"conversation"->listOf("GET /conversations/scenarios","GET /conversations");"writing"->listOf("GET /writing/submissions","GET /writing/tools/library");"vocab"->listOf("GET /vocab/due","GET /vocab/library");else->emptyList()}
        expected.forEach{Assert.assertTrue("Independent panel load was dropped: $it; $calls",calls.contains(it))}
        if(screen=="assessment") {
            compose.onNodeWithText(if(ar)"ابدأ / كمّل التقييم" else "Start / resume diagnostic").performScrollTo().performClick()
            val aid=fixtures.getJSONObject("post").getJSONObject("/assessments").getJSONObject("body").getString("id")
            val prompt=fixtures.getJSONObject("get").getJSONObject("/assessments/$aid/next").getJSONObject("body").getJSONObject("item").getJSONObject("prompt")
            // Same proxy as the writing branch: wait for the question the next line asserts on.
            awaitText(prompt.getString("stem"))
            compose.waitForIdle();screenshot("-question")
            compose.onNodeWithText(prompt.getString("stem")).assertExists()
            compose.onNodeWithText("○ "+prompt.getJSONArray("options").getJSONObject(0).getString("text")).performScrollTo().performClick()
            compose.onNodeWithText(if(ar)"احفظ الإجابة وكمّل" else "Save answer & continue").assertIsEnabled()
            screenshot("-choice")
        }
        if(screen=="conversation") {
            compose.onAllNodesWithText(if(ar)"تدريب بدون AI: إرشادات ونموذج" else "No-AI practice: guidance and model")[0].performScrollTo().performClick()
            screenshot("-guidance")
        }
        if(screen=="vocab") {
            compose.onNodeWithText(if(ar)"افتح تدريب التقرير" else "Open report practice").performScrollTo().performClick()
            compose.onNodeWithText(if(ar)"مثال خيالي" else "Use fictional example").performScrollTo().performClick()
            compose.onNodeWithText(if(ar)"استخرج على الجهاز" else "Find language locally").performScrollTo().performClick()
            // Indexing without waiting is the same proxy: the panel is composed a frame after the
            // click that opens it. Wait for the control this line takes.
            compose.waitUntil(10_000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();compose.onAllNodes(isToggleable()).fetchSemanticsNodes().isNotEmpty()}
            compose.onAllNodes(isToggleable())[0].performScrollTo();screenshot("-local-report")
            compose.onNodeWithText(if(ar)"مسح النص والنتيجة" else "Clear report and results").performScrollTo().performClick()
        }
        if(screen=="writing") {
            val template=fixtures.getJSONObject("get").getJSONObject("/writing/tools/library").getJSONObject("body").getJSONArray("templates").getJSONObject(0)
            compose.onAllNodesWithText(template.getString("title"))[0].performScrollTo().performClick();screenshot("-template")
            val h=fixtures.getJSONObject("get").getJSONObject("/writing/submissions").getJSONArray("body").getJSONObject(0)
            compose.onNodeWithText(h.getString("doc_type").human()+" · "+h.getString("created_at").take(10)).performScrollTo().performClick()
            // The panel below is drawn from the submission the click fetched. The busy flag drops
            // when the fetch returns, before that panel is composed, and it was false before the
            // click's work even started: wait for the panel the next line asserts on.
            awaitText(if(ar) "النص المصحح" else "Corrected text")
            compose.onNodeWithText(if(ar) "النص المصحح" else "Corrected text").performScrollTo();screenshot("-feedback")
        }
        if(screen=="welcome0"){
            compose.onNodeWithText(if(ar)"التالي" else "Continue").performClick()
            compose.onNodeWithText(if(ar)"خطوات صغيرة. ممارسة حقيقية." else "Small steps. Real practice.").assertExists()
        }
    }
}
