package com.qenglish.app
import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WritingStrandUiTest {
    @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val server=MockWebServer()
    @Volatile private var showSavedHistory=false
    @Before fun start() {
        server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {
            val body=when(r.requestUrl!!.encodedPath) {
                "/practice/attempts" -> if(showSavedHistory && r.requestUrl!!.queryParameter("unit_id")=="work-writing-observations-guided") JSONObject(javaClass.getResource("/practice06_saved.json")!!.readText()) else JSONObject().put("attempts",JSONArray())
                "/practice/summary" -> JSONObject().put("first_drafts",2).put("revisions",1).put("tasks_attempted",1).put("total_saves",3).put("task_activity",JSONArray())
                else -> JSONObject().put("timezone","Africa/Cairo").put("language","en")
            }
            return MockResponse().setHeader("Content-Type","application/json").setBody(body.toString())
        }}
        server.start()
    }
    @After fun stop(){server.shutdown()}
    private fun show(ar:Boolean) {
        val repo=Repository(ApplicationProvider.getApplicationContext())
        val wire=Retrofit.Builder().baseUrl(server.url("/")).client(okhttp3.OkHttpClient.Builder().callTimeout(2,TimeUnit.SECONDS).build()).build().create(Wire::class.java)
        fun set(name:String,value:Any){Repository::class.java.getDeclaredField(name).apply{isAccessible=true}.set(repo,value)}
        set("wire",wire);set("auth",wire);set("owner","local-strand-ui")
        set("session",JSONObject().put("access_token","local-synthetic-only").put("expires_local",System.currentTimeMillis()+3600000))
        // Signed in, or the repository reads its bundled copy and never calls the wire at all: the
        // wait below counts the wire's two calls, so with signedIn false it could never be met.
        set("signedIn",true)
        val model=AppModel(repo)
        // The model restores a session on its own coroutine and leaves the learner signed out, which
        // also clears the owner this screen keys its work by. Sign in on the repo the model already
        // holds, let the restore finish, then write it again, or the screen opens for a learner it
        // cannot see and asks the server for nothing at all.
        set("signedIn",true)
        compose.awaitCondition(10_000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();model.state.value.ready}
        set("owner","local-strand-ui")
        set("session",JSONObject().put("access_token","local-synthetic-only").put("expires_local",System.currentTimeMillis()+3600000))
        set("signedIn",true)
        compose.setContent { QEnglishTheme(arabic=ar,dark=false) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) { PracticeStudio(model,AppState(ready=true,signedIn=true,arabic=ar)) }
        }}
        // A request count is not what the learner sees: the screen is ready when the strand it offers
        // is on it. The old wait counted wire calls, so it timed out whenever the screen opened
        // before the account was resolved, which is what was happening.
        compose.awaitCondition(15_000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            val headings = listOf("Linked B1/B2 writing strand: four modules","مسار كتابة B1/B2: أربع وحدات مترابطة")
            headings.any { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }}
    }
    private fun shot(name:String) {
        val file=File("build/screenshots06/$name.png");file.parentFile!!.mkdirs()
        val decor=compose.activity.window.decorView
        val bitmap=android.graphics.Bitmap.createBitmap(decor.width,decor.height,android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnIdle {decor.draw(android.graphics.Canvas(bitmap))}
        file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun englishFreshCaseModelIsGatedWithoutUnaidedClaim() {
        show(false)
        compose.onNodeWithText("Linked B1/B2 writing strand: four modules").performScrollTo().performClick()
        val title="1.3 Observation, scope and a careful finding · Use a fresh case"
        compose.onAllNodesWithText(title).filter(hasClickAction()).onFirst().performScrollTo().performClick()
        compose.onNodeWithText("Compare an annotated model").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Fresh-case model unlocks after a cloud first-draft save. Informal practice, not a secure examination.").performScrollTo().assertExists()
        shot("native-fresh-model-gate-en")
        compose.onNodeWithText("Model state is client-reported, not proof of an unaided answer.").assertExists()
    }
    @Test fun actualLocalApiSnapshotsRenderWithoutAnImprovementGrade() {
        showSavedHistory=true;show(false)
        compose.onNodeWithText("Linked B1/B2 writing strand: four modules").performScrollTo().performClick()
        val catalog=JSONObject(javaClass.getResource("/practice06.json")!!.readText())
        compose.onAllNodesWithText(catalog.a("units").getJSONObject(1).s("title")).filter(hasClickAction()).onFirst().performScrollTo().performClick()
        val response=JSONObject(javaClass.getResource("/practice06_saved.json")!!.readText())
        val saved=response.a("attempts").getJSONObject(0)
        compose.awaitCondition(5000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();compose.onAllNodesWithText("revised / "+saved.s("created_at")).fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("revised / "+saved.s("created_at")).performScrollTo().performClick()
        compose.onNodeWithText("Saved first draft").performScrollTo().assertExists()
        compose.onNodeWithText(saved.o("first_draft").s("text")).performScrollTo().assertExists()
        compose.onNodeWithText("Saved revision").assertExists()
        shot("native-saved-snapshots-en")
        compose.onNodeWithText("8 → 93 words, not an improvement score").performScrollTo().assertExists()
        compose.onNodeWithText("Model state (client-reported): Opened before save").assertExists()
        shot("native-saved-comparison-en")
    }
    @Test fun arabicStrandHasContextVocabularyAndHonestActivity() {
        show(true)
        compose.onNodeWithText("مسار كتابة B1/B2: أربع وحدات مترابطة").performScrollTo().performClick()
        val catalog=JSONObject(javaClass.getResource("/practice06.json")!!.readText())
        val title=catalog.a("units").getJSONObject(0).s("title_ar")
        compose.onAllNodesWithText(title).filter(hasClickAction()).onFirst().performScrollTo().performClick()
        compose.onNodeWithText("sampled units: Units selected for the stated inspection.").performScrollTo().assertExists()
        shot("native-strand-vocabulary-ar")
        compose.onNodeWithText("نشاط محفوظ، مش درجة لغة").performScrollTo().assertExists()
        compose.onNodeWithText("مسودات أولى: 2 · مراجعات: 1 · مهام لها محاولات: 1").performScrollTo().assertExists()
        shot("native-strand-activity-ar")
    }
}
