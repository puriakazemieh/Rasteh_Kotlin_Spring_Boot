package com.kazemieh.rasteh.directory.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant

class ShopDirectoryDomainTest {
    @Test
    fun `evaluates Iranian split-shift bazaar hours accurately in Asia Tehran`() {
        // 2026-12-27 is Sunday -> dayOfWeekIran = 1
        // Morning shift: 09:00..13:00 (540..780), Afternoon shift: 15:00..20:00 (900..1200)
        val shifts = listOf(
            OpeningShift(dayOfWeekIran = 1, openMinute = 540, closeMinute = 780),
            OpeningShift(dayOfWeekIran = 1, openMinute = 900, closeMinute = 1200),
        )

        // 12:30 Tehran (+03:30) = 09:00 UTC -> open, 30 min until close
        val morningClock = Clock.fixed(Instant.parse("2026-12-27T09:00:00Z"), ShopOpeningHoursEvaluator.TEHRAN_ZONE)
        val morningStatus = ShopOpeningHoursEvaluator.evaluate(shifts, morningClock)
        assertThat(morningStatus.openNow).isTrue()
        assertThat(morningStatus.minutesUntilClose).isEqualTo(30)

        // 14:00 Tehran (+03:30) = 10:30 UTC -> mid-day break (closed)
        val breakClock = Clock.fixed(Instant.parse("2026-12-27T10:30:00Z"), ShopOpeningHoursEvaluator.TEHRAN_ZONE)
        assertThat(ShopOpeningHoursEvaluator.evaluate(shifts, breakClock).openNow).isFalse()

        // 16:00 Tehran (+03:30) = 12:30 UTC -> afternoon shift (open)
        val afternoonClock = Clock.fixed(Instant.parse("2026-12-27T12:30:00Z"), ShopOpeningHoursEvaluator.TEHRAN_ZONE)
        assertThat(ShopOpeningHoursEvaluator.evaluate(shifts, afternoonClock).openNow).isTrue()
    }
}
