package com.kazemieh.rasteh.waitlist.application

import com.kazemieh.rasteh.waitlist.domain.CheckInQrHasher
import com.kazemieh.rasteh.waitlist.domain.WaitlistEstimator
import com.kazemieh.rasteh.waitlist.domain.WaitlistStatus
import com.kazemieh.rasteh.waitlist.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

@Service
class WaitlistService(
    private val ticketRepository: ShopWaitlistTicketRepository,
    private val offerRepository: ShopCheckInOfferRepository,
    private val redemptionRepository: ShopCheckInRedemptionRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val activeStatuses = listOf(WaitlistStatus.WAITING.name, WaitlistStatus.CALLED.name)

    @Transactional
    fun joinWaitlist(shopLocationId: Long, userId: Long, partyNote: String = ""): ShopWaitlistTicketEntity {
        val alreadyActive = ticketRepository.existsByShopLocationIdAndUserIdAndStatusIn(
            shopLocationId,
            userId,
            activeStatuses,
        )
        require(!alreadyActive) { "User already has an active waitlist ticket at this shop" }

        val ahead = ticketRepository.countByShopLocationIdAndStatusIn(shopLocationId, activeStatuses).toInt()
        val nextNum = (ticketRepository.findTopByShopLocationIdOrderByQueueNumberDesc(shopLocationId)?.queueNumber ?: 0) + 1
        val now = OffsetDateTime.now(clock)
        return ticketRepository.save(
            ShopWaitlistTicketEntity(
                shopLocationId = shopLocationId,
                userId = userId,
                partyNote = partyNote.trim().take(255),
                queueNumber = nextNum,
                estimatedWaitMinutes = WaitlistEstimator.estimateWaitMinutes(ahead),
                status = WaitlistStatus.WAITING.name,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    @Transactional(readOnly = true)
    fun listMyTickets(userId: Long): List<ShopWaitlistTicketEntity> =
        ticketRepository.findAllByUserIdOrderByCreatedAtDesc(userId)

    @Transactional(readOnly = true)
    fun listActiveCheckInOffers(shopLocationId: Long): List<ShopCheckInOfferEntity> {
        val now = OffsetDateTime.now(clock)
        return offerRepository.findAllByShopLocationIdAndActiveTrue(shopLocationId)
            .filter { it.expiresAt == null || it.expiresAt!!.isAfter(now) }
    }

    @Transactional
    fun redeemCheckInOffer(offerId: Long, userId: Long, rawQrSecret: String): ShopCheckInRedemptionEntity {
        val offer = offerRepository.findById(offerId)
            .orElseThrow { NoSuchElementException("Check-in offer $offerId not found") }
        require(offer.active) { "Check-in offer is inactive" }
        val now = OffsetDateTime.now(clock)
        require(offer.expiresAt == null || offer.expiresAt!!.isAfter(now)) { "Check-in offer has expired" }
        if (!CheckInQrHasher.matches(rawQrSecret, offer.qrSecretHash)) {
            throw SecurityException("Invalid shop check-in QR secret")
        }
        val usedCount = redemptionRepository.countByOfferIdAndUserId(offerId, userId)
        require(usedCount < offer.maxRedemptionsPerUser) {
            "Maximum check-in redemptions (${offer.maxRedemptionsPerUser}) reached for this offer"
        }
        return redemptionRepository.save(
            ShopCheckInRedemptionEntity(
                offerId = offerId,
                shopLocationId = offer.shopLocationId,
                userId = userId,
                redeemedAt = now,
            ),
        )
    }
}
