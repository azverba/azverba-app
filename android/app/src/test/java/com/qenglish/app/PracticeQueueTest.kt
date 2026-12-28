package com.qenglish.app
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class PracticeQueueTest {
    @Test fun practiceQueuePersistsOriginalPayloadAndSeparatesAccounts() = runBlocking {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val name="practice-queue-test.db";context.deleteDatabase(name)
        var db=androidx.room.Room.databaseBuilder(context,LocalDb::class.java,name).allowMainThreadQueries().build()
        val body=obj("client_id" to "fixed-id","unit_id" to "status-a1","stage" to "first","text" to "Fictional practice draft").toString()
        db.dao().enqueue(Pending("fixed-id","test-owner","practice/attempts",body));db.close()
        db=androidx.room.Room.databaseBuilder(context,LocalDb::class.java,name).allowMainThreadQueries().build()
        assertEquals(0,db.dao().pending("another-owner").size)
        assertEquals(body,db.dao().pending("test-owner")[0].body)
        try {drainQueue(db.dao(),"test-owner"){throw java.io.IOException("offline")}} catch(_:java.io.IOException){}
        assertEquals(1,db.dao().pending("test-owner").size)
        var sent="";assertEquals(1,drainQueue(db.dao(),"test-owner"){sent=it.body})
        assertEquals(body,sent);assertEquals(0,db.dao().pending("test-owner").size)
        db.close();context.deleteDatabase(name);Unit
    }
}
