package com.qenglish.app

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last fatal error on the phone, so it can be sent without a cable.
 *
 * The app keeps no log of its own, so a crash on a real phone used to leave nothing behind: the
 * learner saw the app close and there was nothing to read afterwards. This writes one plain text
 * file with the version, the phone, the time and the stack trace. Settings offers to save it, and
 * he can send it like any other file. It is never sent anywhere by the app itself.
 */
object CrashLog {
    private const val NAME = "last-error.txt"

    /** The last recorded error, or empty when nothing has failed on this phone. */
    fun read(context: Context): String =
        runCatching { file(context).takeIf { it.exists() }?.readText() ?: "" }.getOrDefault("")

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }

    /** Installs the recorder once, from the application, so a crash on any thread is written. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Recorder) return
        Thread.setDefaultUncaughtExceptionHandler(Recorder(app, previous))
    }

    /** Writes one error down. Public so a test can record one without killing the process. */
    fun record(context: Context, error: Throwable, thread: Thread = Thread.currentThread()) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val whenText = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val text =
            buildString {
                appendLine("Azverba ${BuildConfig.VERSION_NAME}")
                appendLine("when: $whenText")
                appendLine(
                    "phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
                )
                appendLine("thread: ${thread.name}")
                appendLine()
                append(trace)
            }
        runCatching { file(context).writeText(text) }
    }

    private fun file(context: Context): File = File(context.filesDir, NAME)

    private class Recorder(
        private val context: Context,
        private val previous: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            // Write first, hand over second: the system handler kills the process.
            runCatching { record(context, error, thread) }
            previous?.uncaughtException(thread, error)
        }
    }
}
