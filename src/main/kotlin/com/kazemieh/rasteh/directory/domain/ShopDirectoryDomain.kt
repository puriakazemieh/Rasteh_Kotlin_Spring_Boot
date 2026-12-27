package com.kazemieh.rasteh.directory.domain

import java.time.Clock
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.ZoneId

data class OpeningShift(
    val dayOfWeekIran: Int, // 0=Saturday, 1=Sunday, 2=Monday, 3=Tuesday, 4=Wednesday, 5=Thursday, 6=Friday
    val openMinute: Int?,
    val closeMinute: Int?,
    val isClosed: Boolean = false,
)

data class OpenNowStatus(
    val openNow: Boolean,
    val minutesUntilClose: Int? = null,
    val labelFa: String,
)

/**
 * Evaluates split-shift Iranian bazaar opening hours strictly in Asia/Tehran timezone.
 */
object ShopOpeningHoursEvaluator {
    val TEHRAN_ZONE: ZoneId = ZoneId.of("Asia/Tehran")

    fun toIranDayOfWeek(day: DayOfWeek): Int = when (day) {
        DayOfWeek.SATURDAY -> 0
        DayOfWeek.SUNDAY -> 1
        DayOfWeek.MONDAY -> 2
        DayOfWeek.TUESDAY -> 3
        DayOfWeek.WEDNESDAY -> 4
        DayOfWeek.THURSDAY -> 5
        DayOfWeek.FRIDAY -> 6
    }

    fun evaluate(shifts: List<OpeningShift>, clock: Clock = Clock.system(TEHRAN_ZONE)): OpenNowStatus {
        val nowTehran = ZonedDateTime.now(clock).withZoneSameInstant(TEHRAN_ZONE)
        val today = toIranDayOfWeek(nowTehran.dayOfWeek)
        val minuteOfDay = nowTehran.hour * 60 + nowTehran.minute

        val todayShifts = shifts.filter { it.dayOfWeekIran == today && !it.isClosed }
        val activeShift = todayShifts.firstOrNull { shift ->
            val open = shift.openMinute ?: return@firstOrNull false
            val close = shift.closeMinute ?: return@firstOrNull false
            minuteOfDay in open until close
        }

        if (activeShift != null) {
            val remaining = activeShift.closeMinute!! - minuteOfDay
            val label = if (remaining <= 60) "باز است (تا $remaining دقیقه دیگر می‌بندد)" else "الان باز است"
            return OpenNowStatus(openNow = true, minutesUntilClose = remaining, labelFa = label)
        }

        return OpenNowStatus(openNow = false, minutesUntilClose = null, labelFa = "الان بسته است")
    }
}
