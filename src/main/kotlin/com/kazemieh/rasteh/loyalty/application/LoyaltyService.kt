package com.kazemieh.rasteh.loyalty.application

import com.kazemieh.rasteh.loyalty.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

/**
 * Non-monetary loyalty stamp cards and anti-fraud referrals.
 * Never creates cash-convertible wallet liabilities.
 */
@Service("localLoyaltyService")
class LoyaltyService(
    private val programRepository: ShopStampProgramRepository,
    private val cardRepository: UserStampCardRepository,
    private val ledgerRepository: StampLedgerEventRepository,
    private val referralRepository: NeighborhoodReferralRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional(readOnly = true)
    fun listPrograms(shopLocationId: Long): List<ShopStampProgramEntity> =
        programRepository.findAllByShopLocationIdAndActiveTrue(shopLocationId)

    @Transactional
    fun earnStamp(programId: Long, userId: Long, idempotencyKey: String): UserStampCardEntity {
        require(idempotencyKey.isNotBlank()) { "idempotencyKey is required" }
        val program = programRepository.findById(programId)
            .orElseThrow { NoSuchElementException("Stamp program $programId not found") }
        require(program.active) { "Stamp program is inactive" }

        val card = cardRepository.findByProgramIdAndUserId(programId, userId)
            ?: cardRepository.save(
                UserStampCardEntity(
                    programId = programId,
                    shopLocationId = program.shopLocationId,
                    userId = userId,
                    updatedAt = OffsetDateTime.now(clock),
                ),
            )

        if (ledgerRepository.existsByIdempotencyKey(idempotencyKey)) {
            return card
        }

        val now = OffsetDateTime.now(clock)
        card.stampsEarned += 1
        card.updatedAt = now
        val saved = cardRepository.save(card)
        ledgerRepository.save(
            StampLedgerEventEntity(
                cardId = saved.id ?: 0L,
                idempotencyKey = idempotencyKey,
                eventType = "EARN",
                delta = 1,
                createdAt = now,
            ),
        )
        return saved
    }

    @Transactional
    fun redeemReward(programId: Long, userId: Long, idempotencyKey: String): UserStampCardEntity {
        require(idempotencyKey.isNotBlank()) { "idempotencyKey is required" }
        val program = programRepository.findById(programId)
            .orElseThrow { NoSuchElementException("Stamp program $programId not found") }
        val card = cardRepository.findByProgramIdAndUserId(programId, userId)
            ?: throw NoSuchElementException("Stamp card not found")
        if (ledgerRepository.existsByIdempotencyKey(idempotencyKey)) return card
        require(card.stampsEarned >= program.requiredStamps) {
            "Insufficient stamps (${card.stampsEarned}/${program.requiredStamps})"
        }
        val now = OffsetDateTime.now(clock)
        card.stampsEarned -= program.requiredStamps
        card.redeemedCount += 1
        card.updatedAt = now
        val saved = cardRepository.save(card)
        ledgerRepository.save(
            StampLedgerEventEntity(
                cardId = saved.id ?: 0L,
                idempotencyKey = idempotencyKey,
                eventType = "REDEEM",
                delta = -program.requiredStamps,
                createdAt = now,
            ),
        )
        return saved
    }

    @Transactional(readOnly = true)
    fun listMyCards(userId: Long): List<UserStampCardEntity> =
        cardRepository.findAllByUserIdOrderByUpdatedAtDesc(userId)

    @Transactional
    fun registerReferral(referrerUserId: Long, refereeUserId: Long, referralCode: String): NeighborhoodReferralEntity {
        require(referrerUserId != refereeUserId) { "Self-referral is forbidden" }
        require(referralCode.isNotBlank()) { "referralCode is required" }
        require(!referralRepository.existsByRefereeUserId(refereeUserId)) {
            "Referee user has already used a referral code"
        }
        return referralRepository.save(
            NeighborhoodReferralEntity(
                referrerUserId = referrerUserId,
                refereeUserId = refereeUserId,
                referralCode = referralCode.trim(),
                status = "PENDING",
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }
}
