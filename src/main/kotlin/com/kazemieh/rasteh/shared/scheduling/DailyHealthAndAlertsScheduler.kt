package com.kazemieh.rasteh.shared.scheduling

import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.features.PriceAlertRepository
import com.kazemieh.rasteh.platform.application.PlatformService
import com.kazemieh.rasteh.platform.domain.NotificationChannel
import com.kazemieh.rasteh.scorecard.application.SellerScorecardService
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * Daily scheduled maintenance for:
 * 1) Recomputing `seller_health_snapshots` from real `shop_offers_v1` freshness metrics (13H).
 * 2) Triggering and deactivating active `price_alerts` when a product price meets or drops below target (13A/13E).
 */
@Component
class DailyHealthAndAlertsScheduler(
    private val shopLocationRepository: CanonicalShopLocationRepository,
    private val shopOfferRepository: ShopOfferRepository,
    private val sellerScorecardService: SellerScorecardService,
    private val priceAlertRepository: PriceAlertRepository,
    private val platformService: PlatformService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "\${app.lifecycle.daily-health-cron:0 0 3 * * *}")
    @Transactional
    fun runDailySweepScheduled() {
        val updatedSnapshots = recomputeSellerHealthSnapshots()
        val firedAlerts = sweepPriceAlerts()
        if (updatedSnapshots > 0 || firedAlerts > 0) {
            log.info("Daily sweep completed: sellerHealthSnapshots={}, priceAlertsFired={}", updatedSnapshots, firedAlerts)
        }
    }

    @Transactional
    fun recomputeSellerHealthSnapshots(): Int {
        val locations = shopLocationRepository.findAll()
        var updated = 0
        for (loc in locations) {
            val offers = shopOfferRepository.findAllByShopLocationIdAndActiveTrue(loc.id)
            if (offers.isEmpty()) continue
            val freshCount = offers.count { !it.stale }
            sellerScorecardService.computeAndSaveSnapshot(
                shopLocationId = loc.externalShopId,
                freshOffersCount = freshCount,
                totalOffersCount = offers.size,
                responseMedianMinutes = 30,
                oosCancelCount = 0,
                totalOrdersCount = 0,
                verifiedVisits30d = 0,
            )
            updated++
        }
        return updated
    }

    @Transactional
    fun sweepPriceAlerts(): Int {
        val activeAlerts = priceAlertRepository.findAllByActiveTrue()
        var fired = 0
        for (alert in activeAlerts) {
            val product = alert.product ?: continue
            if (!product.active) continue
            if (product.price <= alert.targetPrice) {
                platformService.enqueueNotification(
                    recipientUserId = alert.userId,
                    channel = NotificationChannel.IN_APP,
                    templateKey = "PRICE_ALERT_DROP",
                    dedupeKey = "price-alert:${alert.id}:${product.price.toPlainString()}",
                    mandatory = false,
                    payloadJson = """{"alertId":${alert.id},"productId":${product.id},"price":${product.price.toPlainString()}}""",
                )
                alert.active = false
                priceAlertRepository.save(alert)
                fired++
            }
        }
        return fired
    }
}
