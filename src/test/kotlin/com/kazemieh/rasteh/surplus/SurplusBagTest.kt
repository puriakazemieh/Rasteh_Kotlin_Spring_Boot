package com.kazemieh.rasteh.surplus

import com.kazemieh.rasteh.surplus.application.SurplusBagService
import com.kazemieh.rasteh.surplus.domain.*
import com.kazemieh.rasteh.surplus.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional

class SurplusBagTest {
    @Test
    fun `enforces 30 percent discount, open-box disclosure, and prevents oversell`() {
        assertThrows(IllegalArgumentException::class.java) {
            SurplusBagValidator.validate(SurplusConditionType.FRESH_SURPLUS, "", 1_000_000L, 800_000L, 3)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SurplusBagValidator.validate(SurplusConditionType.OPEN_BOX, "", 1_000_000L, 500_000L, 1)
        }

        val now = Instant.parse("2026-06-01T15:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val bagRepo = mockk<SurplusLocalBagRepository>()
        val resRepo = mockk<SurplusBagReservationRepository>()
        val bag = SurplusLocalBagEntity(
            id = 4L, bagPriceMinorUnits = 500_000L, quantityRemaining = 1, active = true,
            pickupWindowEnd = OffsetDateTime.ofInstant(now.plusSeconds(3600), ZoneOffset.UTC),
        )
        every { bagRepo.findById(4L) } returns Optional.of(bag)
        every { bagRepo.save(any()) } answers { firstArg() }
        every { resRepo.save(any()) } answers { firstArg() }

        val service = SurplusBagService(bagRepo, resRepo, clock)
        assertThrows(IllegalArgumentException::class.java) { service.reserveBag(4L, 10L, 2) }
        val res = service.reserveBag(4L, 10L, 1)
        assertEquals(500_000L, res.totalMinorUnits)
        assertEquals(0, bag.quantityRemaining)
    }
}
