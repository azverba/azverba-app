package com.qenglish.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.*

object DailyReminder {
    const val CHANNEL = "daily_learning"

    /** One reminder a day, on unless he turns it off. 20:00 local, after a work day. */
    const val DEFAULT_HOUR = 20
    const val DEFAULT_MINUTE = 0

    /** Sets the reminder on the first launch only; never overrides a choice he already made. */
    fun ensureDefault(c: Context): Boolean {
        val p = prefs(c)
        if (p.contains("enabled")) return false
        p.edit()
            .putBoolean("enabled", true)
            .putInt("hour", DEFAULT_HOUR)
            .putInt("minute", DEFAULT_MINUTE)
            .apply()
        channel(c)
        schedule(c)
        return true
    }

    fun nextTime(now: ZonedDateTime, hour: Int, minute: Int): ZonedDateTime {
        val candidate = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        return if (candidate.isAfter(now)) candidate else candidate.plusDays(1)
    }

    fun prefs(c: Context) = c.getSharedPreferences("daily_reminder", Context.MODE_PRIVATE)

    private fun intent(c: Context) =
        PendingIntent.getBroadcast(
            c,
            42,
            Intent(c, ReminderReceiver::class.java).setAction("com.qenglish.app.DAILY_REMINDER"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun schedule(c: Context) {
        val p = prefs(c)
        if (!p.getBoolean("enabled", false)) return
        val time = nextTime(ZonedDateTime.now(), p.getInt("hour", DEFAULT_HOUR), p.getInt("minute", DEFAULT_MINUTE))
        c.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                time.toInstant().toEpochMilli(),
                intent(c),
            )
    }

    fun disable(c: Context) {
        prefs(c).edit().putBoolean("enabled", false).apply()
        c.getSystemService(AlarmManager::class.java).cancel(intent(c))
        NotificationManagerCompat.from(c).cancel(42)
    }

    fun channel(c: Context) {
        c.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(
                        CHANNEL,
                        "Daily learning",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    )
                    .apply { description = "Your optional QEnglish learning reminder" }
            )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (!DailyReminder.prefs(c).getBoolean("enabled", false)) return
        if (i.action == "com.qenglish.app.DAILY_REMINDER") {
            DailyReminder.channel(c)
            if (
                Build.VERSION.SDK_INT < 33 ||
                    ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED
            ) {
                val open =
                    PendingIntent.getActivity(
                        c,
                        42,
                        Intent(c, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                runCatching {
                    NotificationManagerCompat.from(c)
                        .notify(
                            42,
                            NotificationCompat.Builder(c, DailyReminder.CHANNEL)
                                .setSmallIcon(com.qenglish.app.R.drawable.ic_qenglish)
                                .setContentTitle("QEnglish · وقت الإنجليزي")
                                .setContentText(
                                    "A small session today. Practise English for your work."
                                )
                                .setContentIntent(open)
                                .setAutoCancel(true)
                                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                                .build(),
                        )
                }
            }
        }
        DailyReminder.schedule(c)
    }
}

@Composable
fun ReminderSettings() {
    val c = LocalContext.current
    val p = remember { DailyReminder.prefs(c) }
    var enabled by remember { mutableStateOf(p.getBoolean("enabled", true)) }
    var hour by remember { mutableIntStateOf(p.getInt("hour", DailyReminder.DEFAULT_HOUR)) }
    var minute by remember { mutableIntStateOf(p.getInt("minute", DailyReminder.DEFAULT_MINUTE)) }
    var note by remember { mutableStateOf("") }
    fun enable() {
        DailyReminder.channel(c)
        enabled = true
        p.edit().putBoolean("enabled", true).putInt("hour", hour).putInt("minute", minute).apply()
        DailyReminder.schedule(c)
        note = "Reminder enabled at device local time. Android battery settings can delay it."
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) enable()
            else {
                note = "Notifications were not allowed. Reminder stays off."
                enabled = false
                DailyReminder.disable(c)
            }
        }
    Panel {
        Text(
            "Daily reminder / التذكير اليومي",
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        )
        Ltr { Text(
            "One reminder a day, on this phone only. It is on by default at %02d:%02d; change the time here or turn it off. Time follows your device timezone; Android battery saving can delay delivery.".format(DailyReminder.DEFAULT_HOUR, DailyReminder.DEFAULT_MINUTE)
        ) }
        Switch(
            checked = enabled,
            onCheckedChange = { on ->
                if (!on) {
                    enabled = false
                    DailyReminder.disable(c)
                    note = "Reminder off."
                } else if (
                    Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(
                            c,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                )
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else enable()
            },
        )
        OutlinedButton(
            onClick = {
                TimePickerDialog(
                        c,
                        { _, h, m ->
                            hour = h
                            minute = m
                            p.edit().putInt("hour", h).putInt("minute", m).apply()
                            if (enabled) DailyReminder.schedule(c)
                        },
                        hour,
                        minute,
                        true,
                    )
                    .show()
            }
        ) {
            Text("Time: %02d:%02d".format(hour, minute))
        }
        if (!NotificationManagerCompat.from(c).areNotificationsEnabled())
            Ltr { Text(
                "Android notifications are off for QEnglish. Enable them in system settings if you want reminders."
            ) }
        if (note.isNotEmpty()) Ltr { Text(note) }
    }
}
