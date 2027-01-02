package com.qenglish.app

import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
class CloudCopyUiTest {
    @get:Rule val compose=androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    @Test fun explicitPreviewConflictAndBackupPreserveLocalCopy() {
        val server=MockWebServer();server.start()
        try {
            val context=ApplicationProvider.getApplicationContext<android.content.Context>();context.deleteDatabase("learning.db")
            val repo=Repository(context)
            fun set(name:String,value:Any){Repository::class.java.getDeclaredField(name).apply {isAccessible=true;set(repo,value)}}
            set("wire",Retrofit.Builder().baseUrl(server.url("/")).build().create(Wire::class.java))
            set("owner","local-test-owner")
            set("session",obj("access_token" to "local-test-only-token","expires_local" to (System.currentTimeMillis()+3600000)))
            val model=AppModel(repo);val local=mutableStateOf(obj("text" to "Local fictional draft","doc_type" to "ncr"))
            compose.setContent {QEnglishTheme(arabic=false,dark=false) {Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {CloudCopy(model,AppState(ready=true),"writing-draft",local.value){local.value=it}}}}
            compose.waitForIdle();assertEquals(0,server.requestCount)
            // The panel enables its buttons only after the local draft read has returned. Waiting for that
            // state (not just a frame) keeps the read from resuming while a dialog is being composed.
            compose.awaitCondition(20_000) {runCatching {compose.onNodeWithText("Save this copy online").assertIsEnabled()}.isSuccess}
            server.enqueue(MockResponse().setResponseCode(409).setBody("{\"detail\":\"Cloud version changed.\"}"))
            compose.onNodeWithText("Save this copy online").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.awaitCondition(20_000) {compose.onAllNodesWithText("A newer cloud copy exists. Your local copy is unchanged. Inspect and compare before choosing.").fetchSemanticsNodes().size==1}
            compose.onNodeWithText("A newer cloud copy exists. Your local copy is unchanged. Inspect and compare before choosing.").performScrollTo().assertExists()
            assertEquals("Local fictional draft",local.value.s("text"))
            val cloud=obj("key" to "writing-draft","version" to 2,"updated_at" to "2026-11-22T10:00:00Z","payload" to obj("text" to "Other device fictional draft","doc_type" to "ncr"))
            server.enqueue(MockResponse().setBody(cloud.toString()))
            compose.onNodeWithText("Inspect cloud copy").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.awaitCondition(20_000) {compose.onAllNodesWithText("Preview only. Your local copy is unchanged.").fetchSemanticsNodes().size==1}
            compose.onNodeWithText("Preview only. Your local copy is unchanged.").performScrollTo().assertExists()
            assertEquals("Local fictional draft",local.value.s("text"))
            val decor=compose.activity.window.decorView
            val file=java.io.File("build/screenshots05/cloud-preview-en.png");file.parentFile!!.mkdirs()
            val bitmap=android.graphics.Bitmap.createBitmap(decor.width,decor.height,android.graphics.Bitmap.Config.ARGB_8888)
            compose.runOnIdle {decor.draw(android.graphics.Canvas(bitmap))}
            file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            compose.onNodeWithText("Use cloud copy, keep local backup").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick);compose.waitForIdle()
            compose.awaitCondition(20_000) {compose.onAllNodesWithText("Cloud copy opened. Your previous local copy is retained as a backup.").fetchSemanticsNodes().size==1}
            assertEquals("Other device fictional draft",local.value.s("text"))
            compose.onNodeWithText("Restore local backup").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.onNodeWithText("Restore",useUnmergedTree=true).performClick();compose.waitForIdle()
            assertEquals("Local fictional draft",local.value.s("text"))
            compose.onNodeWithText("Forget local backup").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.onNodeWithText("Forget backup",useUnmergedTree=true).performClick();compose.waitForIdle()
            compose.awaitCondition(20_000) {compose.onAllNodesWithText("Local backup forgotten. Current text is unchanged.").fetchSemanticsNodes().size==1}
            compose.onNodeWithText("Restore local backup").assertDoesNotExist()
            assertEquals("Local fictional draft",local.value.s("text"))
            assertEquals(2,server.requestCount)
        } finally {server.shutdown()}
    }
}
