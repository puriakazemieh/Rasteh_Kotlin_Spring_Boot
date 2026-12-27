package com.kazemieh.rasteh.loyalty.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "shop_stamp_programs")
class ShopStampProgramEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "title_fa", nullable = false, length = 180) var titleFa: String = "",
    @Column(name = "required_stamps", nullable = false) var requiredStamps: Int = 5,
    @Column(name = "reward_description_fa", nullable = false, length = 512) var rewardDescriptionFa: String = "",
    @Column(name = "active", nullable = false) var active: Boolean = true,
)

@Entity
@Table(name = "user_stamp_cards")
class UserStampCardEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "program_id", nullable = false) var programId: Long = 0,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "user_id", nullable = false) var userId: Long = 0,
    @Column(name = "stamps_earned", nullable = false) var stampsEarned: Int = 0,
    @Column(name = "redeemed_count", nullable = false) var redeemedCount: Int = 0,
    @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "stamp_ledger_events")
class StampLedgerEventEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "card_id", nullable = false) var cardId: Long = 0,
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128) var idempotencyKey: String = "",
    @Column(name = "event_type", nullable = false, length = 24) var eventType: String = "EARN",
    @Column(name = "delta", nullable = false) var delta: Int = 1,
    @Column(name = "created_at", nullable = false) var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "neighborhood_referrals")
class NeighborhoodReferralEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "referrer_user_id", nullable = false) var referrerUserId: Long = 0,
    @Column(name = "referee_user_id", nullable = false, unique = true) var refereeUserId: Long = 0,
    @Column(name = "referral_code", nullable = false, length = 64) var referralCode: String = "",
    @Column(name = "status", nullable = false, length = 24) var status: String = "PENDING",
    @Column(name = "created_at", nullable = false) var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

interface ShopStampProgramRepository : JpaRepository<ShopStampProgramEntity, Long> {
    fun findAllByShopLocationIdAndActiveTrue(shopLocationId: Long): List<ShopStampProgramEntity>
}

interface UserStampCardRepository : JpaRepository<UserStampCardEntity, Long> {
    fun findByProgramIdAndUserId(programId: Long, userId: Long): UserStampCardEntity?
    fun findAllByUserIdOrderByUpdatedAtDesc(userId: Long): List<UserStampCardEntity>
}

interface StampLedgerEventRepository : JpaRepository<StampLedgerEventEntity, Long> {
    fun existsByIdempotencyKey(idempotencyKey: String): Boolean
}

interface NeighborhoodReferralRepository : JpaRepository<NeighborhoodReferralEntity, Long> {
    fun existsByRefereeUserId(refereeUserId: Long): Boolean
}
