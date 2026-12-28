package com.qenglish.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class PackagedCourseTest {
    /**
     * This reads the packaged course through the same wake budget the offline tests use. It was
     * skipped because the budget expired in one container; the skip dropped the only check that an
     * unopened reading never claims a completion. It runs in CI now.
     */
    @Test fun unopenedReadingIsKeylessUnknownAndNeverBypassesAuthorization()=runBlocking {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>();context.deleteDatabase("learning.db")
        val server=MockWebServer();server.start();val repo=Repository(context)
        fun set(name:String,value:Any){Repository::class.java.getDeclaredField(name).apply {isAccessible=true;set(repo,value)}}
        fun response(code:Int,body:String="{\"detail\":\"Local test response\"}"){server.enqueue(MockResponse().setResponseCode(code).setBody(body))}
        set("wire",Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java))
        set("owner","synthetic-offline-learner-a")
        set("session",obj("access_token" to "not-a-real-token","expires_local" to (System.currentTimeMillis()+3600000)))
        // signedIn is its own flag now, set by restore(). Without it the repository takes the
        // signed-out branch, serves the packaged course, and a 401 never even reaches the wire,
        // so the test could not tell an authorization failure from a healthy read.
        set("signedIn",true)
        try {
            val source=context.assets.open("offline_course05.json").bufferedReader().use{it.readText()}
            for(key in listOf("user_id","owner_id","answer_key","access_token","refresh_token"))assertFalse(source.contains("\"$key\""))
            response(503);val catalog=repo.cacheGet("lessons");assertTrue(catalog.second)
            val rows=JSONArray(catalog.first);assertEquals(224,rows.length())
            assertTrue(rows.objects().all {it.optBoolean("progress_unavailable")&&it.isNull("completed")})
            response(503);val lesson=JSONObject(repo.cacheGet("lessons/"+rows.getJSONObject(0).s("id")).first)
            assertTrue(lesson.optBoolean("progress_unavailable"));assertTrue(lesson.isNull("completed"));assertEquals(0,lesson.a("passed_exercise_ids").length())
            assertTrue(lesson.a("exercises").length()>0)
            response(503);val paths=JSONObject(repo.cacheGet("learning-paths").first)
            assertTrue(paths.optBoolean("progress_unavailable"))
            assertTrue(paths.a("paths").objects().all {it.isNull("completed_modules")})
            for(code in listOf(401,403,404)) {
                response(code)
                try {repo.cacheGet("lessons");fail("A $code must not be bypassed by static fallback")}
                catch(e:SessionExpired){assertEquals(401,e.code);assertEquals("only a 401 ends the session",401,code)}
                catch(e:ApiFailure){assertEquals(code,e.code)}
                // A 401 ends the session, and an ended session is meant to refuse reads, so the rest
                // of this test has to start from a signed-in learner again. That refusal is the
                // behaviour being tested, not a failure of this test.
                set("session",obj("access_token" to "not-a-real-token","expires_local" to (System.currentTimeMillis()+3600000)))
                set("signedIn",true)
                set("sessionRefused",false)
            }
            response(503)
            try{repo.cacheGet("analytics");fail("No invented personal analytics offline")}catch(e:ApiFailure){assertEquals(503,e.code)}
            val known="[{\"id\":\"known-test-id\",\"completed\":true}]"
            response(200,known);assertFalse(repo.cacheGet("lessons").second)
            response(503);assertEquals(known,repo.cacheGet("lessons").first)
            set("owner","synthetic-offline-learner-b");response(503)
            val other=JSONArray(repo.cacheGet("lessons").first)
            assertEquals(224,other.length());assertTrue(other.getJSONObject(0).isNull("completed"))
        } finally {
            (Repository::class.java.getDeclaredField("db").apply {isAccessible=true}.get(repo) as LocalDb).close()
            server.shutdown()
        }
    }
}
