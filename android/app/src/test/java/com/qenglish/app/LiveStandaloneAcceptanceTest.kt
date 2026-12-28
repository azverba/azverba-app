package com.qenglish.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit

/** Explicitly enabled live acceptance for one authorized, disposable learner only.
 * No AI/provider calls. No production auth/session implementation is replaced.
 * The test injects the successful login's in-memory session because host-side
 * Robolectric is not physical Android Keystore acceptance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
class LiveStandaloneAcceptanceTest {
 @Test fun disposableLoginSaveAndReopenNativeProgress() = runBlocking {
  assumeTrue(System.getenv("QE_LIVE_ACCEPT") == "1")
  val uid = System.getenv("QE_LIVE_UID") ?: error("Explicit disposable identity required")
  require(UUID.fromString(uid).toString() == uid)
  val email = System.getenv("QE_LIVE_EMAIL") ?: error("Disposable email required")
  require(email.startsWith("qa-work-") && email.endsWith("@qenglish.invalid"))
  val passwordFile = System.getenv("QE_LIVE_PASSWORD_FILE") ?: error("Private password file required")
  val client = OkHttpClient.Builder().connectTimeout(35,TimeUnit.SECONDS).readTimeout(150,TimeUnit.SECONDS).callTimeout(170,TimeUnit.SECONDS).build()
  val auth = Retrofit.Builder().baseUrl(Repository.AUTH).client(client).build().create(Wire::class.java)
  suspend fun login():JSONObject {
   val response = auth.post("auth/v1/token?grant_type=password",mapOf("apikey" to Repository.PUBLIC_KEY),obj("email" to email,"password" to File(passwordFile).readText().trimEnd()).toString().toRequestBody("application/json".toMediaType()))
   assertTrue("Disposable password sign-in must succeed",response.isSuccessful)
   val session = JSONObject(response.body()!!.string())
   assertEquals("Login must match the approved disposable identity",uid,session.o("user").s("id"))
   assertEquals("Login email must be the disposable identity",email,session.o("user").s("email"))
   session.put("expires_local",System.currentTimeMillis()+3_600_000)
   return session
  }
  fun repo(session:JSONObject):Repository {
   val context=ApplicationProvider.getApplicationContext<android.content.Context>()
   return Repository(context).apply {
    Repository::class.java.getDeclaredField("owner").apply{isAccessible=true}.set(this,uid)
    Repository::class.java.getDeclaredField("session").apply{isAccessible=true}.set(this,session)
   }
  }
  val first = repo(login())
  JSONObject(first.get("/me/profile"))
  val catalogue = JSONArray(first.get("/lessons"))
  assertTrue("Live catalogue must not be empty",catalogue.length()>0)
  val chosen = catalogue.objects().first { it.s("cefr")=="A2" }
  val lessonId = chosen.s("id")
  val detail = JSONObject(first.get("/lessons/$lessonId"))
  val exercises = detail.a("exercises").objects()
  assertTrue("Selected lesson must contain a real saved check",exercises.isNotEmpty())
  for (exercise in exercises) {
   val eid=exercise.s("id")
   var passed=false
   val options=exercise.o("prompt").a("options").length()
   require(options in 1..20)
   for (option in 0 until options) {
    val result=JSONObject(first.post("/lessons/$lessonId/exercises/$eid/answer",obj("option" to option,"client_id" to UUID.randomUUID().toString())))
    if(result.optBoolean("correct",false)){passed=true;break}
   }
   assertTrue("An actual exercise answer must persist",passed)
  }
  val complete=JSONObject(first.post("/lessons/$lessonId/complete"))
  assertTrue("Completion must be saved",complete.optBoolean("completed",false))
  val reopened=repo(login())
  assertTrue("Fresh native client must recover saved completion",JSONObject(reopened.get("/lessons/$lessonId")).optBoolean("completed",false))
  val updated=JSONArray(reopened.get("/lessons")).objects().first{it.s("id")==lessonId}
  assertTrue("Catalogue must reflect persisted completion",updated.optBoolean("completed",false))
  val today=try { JSONObject(reopened.get("/today")) } catch(e:ApiFailure) { assertEquals("New learners have no plan before the diagnostic",404,e.code);JSONObject() }
  val analytics=JSONObject(reopened.get("/analytics"))
  assertTrue("Live analytics must be available",analytics.length()>0)
  val target=System.getenv("QE_LIVE_RESULT")
  if(!target.isNullOrBlank())File(target).writeText(obj("passed" to true,"catalogue_units" to catalogue.length(),"lesson_id" to lessonId,"exercise_checks" to exercises.size,"fresh_password_login" to true,"native_repository_completion_retrieved" to true,"today_available" to (today.length()>0),"analytics_available" to true,"uses_physical_android_keystore" to false,"ai_calls" to 0).toString(2))
 }
}
