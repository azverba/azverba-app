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

class WritingStrandChecksTest {
    @Test fun allNewCasesMatchBackendSpecifiedFeatures() {
        val catalog=JSONObject(javaClass.getResource("/practice06.json")!!.readText())
        val units=catalog.a("units").objects().associateBy { it.s("id") }
        Assert.assertEquals(12,units.size)
        val cases=JSONArray(javaClass.getResource("/practice06_cases.json")!!.readText())
        Assert.assertEquals(36,cases.length())
        cases.objects().forEach { c ->
            val expected=c.o("expected")
            val got=PracticeChecks.check(units[c.s("unit_id")]!!,c.s("text"),c.o("answers"),catalog.s("note"))
            Assert.assertEquals(expected.optInt("word_count"),got.optInt("word_count"))
            for(kind in listOf("checks","retrieval")) for(i in 0 until got.a(kind).length()) {
                Assert.assertEquals(c.s("unit_id")+" / "+kind,expected.a(kind).getJSONObject(i).optBoolean("detected"),got.a(kind).getJSONObject(i).optBoolean("detected"))
            }
        }
    }
}

