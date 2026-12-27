package com.kazemieh.rasteh.trust.application

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Periodically expires overdue quote/reservation records so merchants never see stale holds.
 */
@Component
@ConditionalOnProperty(name = ["app.trust.reservation-expiry-enabled"], havingValue = "true", matchIfMissing = true)
class ReservationExpiryScheduler(
    private val trustService: TrustService,
) {
    private val log = LoggerFactory.getLogger(ReservationExpiryScheduler::class.java)

    @Scheduled(fixedDelayString = "\${app.trust.reservation-expiry-delay-ms:300000}")
    fun expireOverdue() {
        val expiredCount = trustService.expireOverdueReservations()
        if (expiredCount > 0) {
            log.info("Expired {} overdue quote reservations", expiredCount)
        }
    }
}
