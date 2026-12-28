package com.qenglish.app

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class ReminderDefaultTest {
    private val cairo = ZoneId.of("Africa/Cairo")
    private fun at(h: Int, m: Int) = ZonedDateTime.of(2026, 12, 20, h, m, 0, 0, cairo)

    @Test fun theDefaultIsOneEveningReminder() {
        assertEquals(20, DailyReminder.DEFAULT_HOUR)
        assertEquals(0, DailyReminder.DEFAULT_MINUTE)
    }

    @Test fun beforeTheTimeItFiresToday() {
        val next = DailyReminder.nextTime(at(10, 0), DailyReminder.DEFAULT_HOUR, DailyReminder.DEFAULT_MINUTE)
        assertEquals(at(20, 0), next)
    }

    @Test fun afterTheTimeItFiresTomorrow() {
        val next = DailyReminder.nextTime(at(21, 30), DailyReminder.DEFAULT_HOUR, DailyReminder.DEFAULT_MINUTE)
        assertEquals(at(20, 0).plusDays(1), next)
    }

    @Test fun exactlyOnTheTimeItWaitsForTomorrowRatherThanFiringTwice() {
        val next = DailyReminder.nextTime(at(20, 0), DailyReminder.DEFAULT_HOUR, DailyReminder.DEFAULT_MINUTE)
        assertEquals(at(20, 0).plusDays(1), next)
    }

    @Test fun aChosenTimeIsHonoured() {
        val next = DailyReminder.nextTime(at(6, 0), 7, 15)
        assertEquals(at(7, 15), next)
    }
}
