package com.qenglish.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The last error stays on the phone, readable, with the line that failed in it.
 *
 * This is the answer to "the app closed and we have nothing": on his phone there is no cable and
 * no log, so the app writes one file and Settings offers to save it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CrashLogTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun theLastErrorIsKeptWithTheTraceAndThePhone() {
        CrashLog.clear(context)
        assertTrue("nothing recorded yet", CrashLog.read(context).isEmpty())

        CrashLog.record(
            context,
            IllegalStateException(
                "Vertically scrollable component was measured with an infinity maximum height constraints",
            ),
        )

        val text = CrashLog.read(context)
        assertTrue("the exception type is in the file", text.contains("IllegalStateException"))
        assertTrue("the message is in the file", text.contains("infinity maximum height"))
        assertTrue("the app version is in the file", text.contains("Azverba "))
        assertTrue("the phone is in the file", text.contains("Android "))
        assertTrue("a real frame is in the file", text.contains("at com.qenglish.app.CrashLogTest"))
    }
}
