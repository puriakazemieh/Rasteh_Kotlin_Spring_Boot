package com.kazemieh.rasteh.pilot

import com.kazemieh.rasteh.pilot.application.PilotAnalyticsService
import com.kazemieh.rasteh.pilot.domain.*
import com.kazemieh.rasteh.pilot.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class PilotAnalyticsTest {

    @Test
    fun `rejects unconsented events and raw PII inside actorHash`() {
        assertThrows(IllegalArgumentException::class.java) {
            PilotAnalyticsValidator.validateEvent(1, "SEARCH", "abcdef0123456789", consentGranted = false, "evt-1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PilotAnalyticsValidator.validateEvent(1, "SEARCH", "user@example.com-12345", consentGranted = true, "evt-2")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PilotAnalyticsValidator.validateEvent(1, "SEARCH", "09123456789abcdef", consentGranted = true, "evt-3")
        }
        assertDoesNotThrow {
            PilotAnalyticsValidator.validateEvent(1, "SEARCH", "sha256_9f86d081884c7d65", consentGranted = true, "evt-4")
        }
    }

    @Test
    fun `WVLO deduplicates repeated outcomes for the same consumer-shop-week pair and checks thresholds`() {
        val report = WvloCalculator.computeWeekly(
            clusterId = 1L,
            weekKey = "2026-W52",
            outcomes = listOf(
                OutcomeRecord("2026-W52", "hash_user_a_00001", 10L, VerifiedOutcomeType.VERIFIED_VISIT),
                OutcomeRecord("2026-W52", "hash_user_a_00001", 10L, VerifiedOutcomeType.ACCEPTED_QUOTE), // duplicate pair!
                OutcomeRecord("2026-W52", "hash_user_b_00002", 10L, VerifiedOutcomeType.PICKUP_CONFIRMED),
            ),
        )
        assertEquals(3, report.rawOutcomeEvents)
        assertEquals(2, report.uniqueWvloPairs)

        val gaps = WvloCalculator.evaluateReadinessThresholds(
            verifiedActiveShopRatio = 0.50,
            freshBuyableRatio = 0.90,
            noResultRatio = 0.10,
            oosCancelRatio = 0.05,
            seriousComplaintRatio = 0.005,
        )
        assertEquals(listOf("SUPPLY_DENSITY_BELOW_60_PCT", "OOS_CANCEL_RATE_ABOVE_3_PCT"), gaps)

        val eventRepo = mockk<PilotAnalyticsEventRepository>()
        every { eventRepo.findByIdempotencyKey("evt-dup") } returns PilotAnalyticsEventEntity(id = 7L, idempotencyKey = "evt-dup")
        val service = PilotAnalyticsService(eventRepo, mockk(relaxed = true), mockk(relaxed = true))
        val deduped = service.recordEvent(1, "SEARCH", "sha256_9f86d081884c7d65", 1L, 10L, "PRODUCT_ANALYTICS", true, "evt-dup")
        assertEquals(7L, deduped.id)
    }
}
