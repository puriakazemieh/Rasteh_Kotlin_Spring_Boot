package com.kazemieh.rasteh.pricing.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.platform.application.PlatformService
import com.kazemieh.rasteh.platform.domain.NotificationChannel
import com.kazemieh.rasteh.pricing.domain.ComparableOfferInput
import com.kazemieh.rasteh.pricing.domain.DailyPricePoint
import com.kazemieh.rasteh.pricing.domain.PriceIntelligenceEngine
import com.kazemieh.rasteh.pricing.domain.PriceSample
import com.kazemieh.rasteh.pricing.domain.ProductComparisonResponse
import com.kazemieh.rasteh.pricing.persistence.OfferPriceHistoryEntity
import com.kazemieh.rasteh.pricing.persistence.OfferPriceHistoryRepository
import com.kazemieh.rasteh.pricing.persistence.PriceDropAlertEntity
import com.kazemieh.rasteh.pricing.persistence.PriceDropAlertRepository
import com.kazemieh.rasteh.search.domain.SearchScorer
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Service
class PriceIntelligenceService(
    private val shopOfferRepository: ShopOfferRepository,
    private val shopLocationRepository: CanonicalShopLocationRepository,
    private val historyRepository: OfferPriceHistoryRepository,
    private val alertRepository: PriceDropAlertRepository,
    private val platformService: PlatformService,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun compareProductOffers(
        productId: UUID,
        lat: Double? = null,
        lng: Double? = null,
    ): ProductComparisonResponse {
        val offers = shopOfferRepository.findAll().filter { it.active && it.productId == productId }
        val shopsById = shopLocationRepository.findAllById(offers.map { it.shopLocationId }.distinct())
            .associateBy { it.id }

        val inputs = offers.mapNotNull { offer ->
            val shop = shopsById[offer.shopLocationId] ?: return@mapNotNull null
            val distanceKm = if (lat != null && lng != null && shop.lat != null && shop.lng != null) {
                SearchScorer.haversineKm(lat, lng, shop.lat!!, shop.lng!!)
            } else {
                null
            }
            ComparableOfferInput(
                offerId = offer.id,
                productId = offer.productId,
                shopLocationId = shop.id,
                shopName = shop.name,
                saleMode = offer.saleMode,
                priceMinorUnits = offer.priceMinorUnits,
                availableQuantity = (offer.onHand - offer.reserved).coerceAtLeast(0),
                stale = offer.stale,
                lastConfirmedAt = offer.lastConfirmedAt,
                distanceKm = distanceKm,
            )
        }
        return PriceIntelligenceEngine.compare(productId, inputs)
    }

    fun getDailyPriceHistory(productId: UUID, days: Int = 30): List<DailyPricePoint> {
        val safeDays = days.coerceIn(1, 365).toLong()
        val since = OffsetDateTime.now(clock).minusDays(safeDays)
        val rows = historyRepository.findAllByProductIdAndRecordedAtAfterOrderByRecordedAtAsc(productId, since)
        return PriceIntelligenceEngine.aggregateDailyHistory(
            rows.map { PriceSample(it.priceMinorUnits, it.recordedAt) },
        )
    }

    @Transactional
    fun recordPriceSnapshotAndEvaluateAlerts(
        offerId: UUID,
        productId: UUID,
        newPriceMinorUnits: Long,
        stale: Boolean = false,
    ): Int {
        require(newPriceMinorUnits >= 0L) { "priceMinorUnits must not be negative" }
        val now = OffsetDateTime.now(clock)
        historyRepository.save(
            OfferPriceHistoryEntity(
                offerId = offerId,
                productId = productId,
                priceMinorUnits = newPriceMinorUnits,
                recordedAt = now,
            ),
        )
        if (stale || newPriceMinorUnits <= 0L) return 0

        val day = now.withOffsetSameInstant(ZoneOffset.UTC).toLocalDate()
        val matchingAlerts = alertRepository.findAllByProductIdAndActiveTrueAndTargetPriceMinorUnitsGreaterThanEqual(
            productId = productId,
            currentPriceMinorUnits = newPriceMinorUnits,
        )
        var triggered = 0
        matchingAlerts.forEach { alert ->
            val dedupeKey = PriceIntelligenceEngine.alertDailyDedupeKey(alert.userId, productId, day)
            val enqueued = platformService.enqueueNotification(
                dedupeKey = dedupeKey,
                recipientUserId = alert.userId,
                channel = NotificationChannel.IN_APP,
                templateKey = "PRICE_DROP_ALERT",
                mandatory = false,
                userPreferenceEnabled = true,
                payloadJson = """{"productId":"$productId","priceMinorUnits":$newPriceMinorUnits}""",
            )
            if (enqueued != null) {
                alert.lastTriggeredAt = now
                alertRepository.save(alert)
                triggered++
            }
        }
        return triggered
    }

    @Transactional
    fun upsertAlert(userId: Long, productId: UUID, targetPriceMinorUnits: Long): PriceDropAlertEntity {
        require(targetPriceMinorUnits > 0L) { "targetPriceMinorUnits must be positive" }
        val existing = alertRepository.findByUserIdAndProductId(userId, productId)
        return if (existing != null) {
            existing.targetPriceMinorUnits = targetPriceMinorUnits
            existing.active = true
            alertRepository.save(existing)
        } else {
            alertRepository.save(
                PriceDropAlertEntity(
                    userId = userId,
                    productId = productId,
                    targetPriceMinorUnits = targetPriceMinorUnits,
                    active = true,
                ),
            )
        }
    }

    @Transactional
    fun disableAlert(userId: Long, productId: UUID) {
        alertRepository.findByUserIdAndProductId(userId, productId)?.let {
            it.active = false
            alertRepository.save(it)
        }
    }

    fun listMyAlerts(userId: Long): List<PriceDropAlertEntity> =
        alertRepository.findAllByUserIdAndActiveTrueOrderByCreatedAtDesc(userId)
}
