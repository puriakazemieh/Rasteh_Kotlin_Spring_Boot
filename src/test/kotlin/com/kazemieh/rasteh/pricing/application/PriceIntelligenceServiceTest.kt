package com.kazemieh.rasteh.pricing.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.platform.application.PlatformService
import com.kazemieh.rasteh.platform.domain.NotificationChannel
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxEntity
import com.kazemieh.rasteh.pricing.persistence.OfferPriceHistoryEntity
import com.kazemieh.rasteh.pricing.persistence.OfferPriceHistoryRepository
import com.kazemieh.rasteh.pricing.persistence.PriceDropAlertEntity
import com.kazemieh.rasteh.pricing.persistence.PriceDropAlertRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class PriceIntelligenceServiceTest {
    private val shopOfferRepository = mockk<ShopOfferRepository>()
    private val shopLocationRepository = mockk<CanonicalShopLocationRepository>()
    private val historyRepository = mockk<OfferPriceHistoryRepository>()
    private val alertRepository = mockk<PriceDropAlertRepository>()
    private val platformService = mockk<PlatformService>()
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-27T12:00:00Z"), ZoneOffset.UTC)

    private val service = PriceIntelligenceService(
        shopOfferRepository = shopOfferRepository,
        shopLocationRepository = shopLocationRepository,
        historyRepository = historyRepository,
        alertRepository = alertRepository,
        platformService = platformService,
        clock = fixedClock,
    )

    @Test
    fun `records append-only snapshot and triggers daily-deduped price drop notification`() {
        val offerId = UUID.randomUUID()
        val productId = UUID.randomUUID()
        val alert = PriceDropAlertEntity(userId = 7L, productId = productId, targetPriceMinorUnits = 500_000L, active = true)

        every { historyRepository.save(any<OfferPriceHistoryEntity>()) } answers { firstArg() }
        every {
            alertRepository.findAllByProductIdAndActiveTrueAndTargetPriceMinorUnitsGreaterThanEqual(productId, 450_000L)
        } returns listOf(alert)
        every {
            platformService.enqueueNotification(
                dedupeKey = "price-drop:7:$productId:2026-12-27",
                recipientUserId = 7L,
                channel = NotificationChannel.IN_APP,
                templateKey = "PRICE_DROP_ALERT",
                mandatory = false,
                userPreferenceEnabled = true,
                payloadJson = any(),
            )
        } returns NotificationOutboxEntity(dedupeKey = "price-drop:7:$productId:2026-12-27")
        every { alertRepository.save(any()) } answers { firstArg() }

        val triggered = service.recordPriceSnapshotAndEvaluateAlerts(offerId, productId, 450_000L, stale = false)
        assertThat(triggered).isEqualTo(1)
        assertThat(alert.lastTriggeredAt).isNotNull()
        verify(exactly = 1) { historyRepository.save(any()) }
    }

    @Test
    fun `does not trigger price drop alerts for stale offers`() {
        val offerId = UUID.randomUUID()
        val productId = UUID.randomUUID()
        every { historyRepository.save(any<OfferPriceHistoryEntity>()) } answers { firstArg() }

        val triggered = service.recordPriceSnapshotAndEvaluateAlerts(offerId, productId, 100_000L, stale = true)
        assertThat(triggered).isEqualTo(0)
        verify(exactly = 0) { platformService.enqueueNotification(any(), any(), any(), any(), any(), any(), any()) }
    }
}
