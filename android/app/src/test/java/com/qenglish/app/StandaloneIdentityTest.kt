package com.qenglish.app

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StandaloneIdentityTest {
    @Test fun independentApplicationIdAndVersion() {
        assertEquals("com.qenglish.work", BuildConfig.APPLICATION_ID)
        assertEquals(41, BuildConfig.VERSION_CODE)
        assertEquals("0.33.3-azverba", BuildConfig.VERSION_NAME)
        assertNotEquals("com.qenglish.app", BuildConfig.APPLICATION_ID)
    }
    @Test fun launcherLabelDistinguishesTheNewApp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("com.qenglish.work", context.packageName)
        assertEquals("Azverba", context.applicationInfo.loadLabel(context.packageManager).toString())
    }
    @Test fun explicitComponentsBelongToTheNewInstallation() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("com.qenglish.work", Intent(context, MainActivity::class.java).component!!.packageName)
        assertEquals("com.qenglish.work", Intent(context, ReminderReceiver::class.java).component!!.packageName)
    }
    @Test fun existingServiceAndIdentityContractRemainUnchanged() {
        assertEquals("https://qenglish-api.onrender.com/", Repository.API)
        assertEquals("https://xduwtuqoavzthltcodmw.supabase.co/", Repository.AUTH)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals(0, context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
    }
}
