package com.kazemieh.rasteh.waitlist.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "shop_waitlist_tickets")
class ShopWaitlistTicketEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "user_id", nullable = false) var userId: Long = 0,
    @Column(name = "party_note", nullable = false, length = 255) var partyNote: String = "",
    @Column(name = "queue_number", nullable = false) var queueNumber: Int = 1,
    @Column(name = "estimated_wait_minutes", nullable = false) var estimatedWaitMinutes: Int = 10,
    @Column(name = "status", nullable = false, length = 24) var status: String = "WAITING",
    @Column(name = "created_at", nullable = false) var createdAt: OffsetDateTime = OffsetDateTime.now(),
    @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "shop_checkin_offers")
class ShopCheckInOfferEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "title_fa", nullable = false, length = 180) var titleFa: String = "",
    @Column(name = "reward_description_fa", nullable = false, length = 512) var rewardDescriptionFa: String = "",
    @Column(name = "qr_secret_hash", nullable = false, length = 128) var qrSecretHash: String = "",
    @Column(name = "max_redemptions_per_user", nullable = false) var maxRedemptionsPerUser: Int = 1,
    @Column(name = "active", nullable = false) var active: Boolean = true,
    @Column(name = "expires_at") var expiresAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "shop_checkin_redemptions")
class ShopCheckInRedemptionEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "offer_id", nullable = false) var offerId: Long = 0,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "user_id", nullable = false) var userId: Long = 0,
    @Column(name = "redeemed_at", nullable = false) var redeemedAt: OffsetDateTime = OffsetDateTime.now(),
)

interface ShopWaitlistTicketRepository : JpaRepository<ShopWaitlistTicketEntity, Long> {
    fun countByShopLocationIdAndStatusIn(shopLocationId: Long, statuses: Collection<String>): Long
    fun existsByShopLocationIdAndUserIdAndStatusIn(shopLocationId: Long, userId: Long, statuses: Collection<String>): Boolean
    fun findTopByShopLocationIdOrderByQueueNumberDesc(shopLocationId: Long): ShopWaitlistTicketEntity?
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<ShopWaitlistTicketEntity>
}

interface ShopCheckInOfferRepository : JpaRepository<ShopCheckInOfferEntity, Long> {
    fun findAllByShopLocationIdAndActiveTrue(shopLocationId: Long): List<ShopCheckInOfferEntity>
}

interface ShopCheckInRedemptionRepository : JpaRepository<ShopCheckInRedemptionEntity, Long> {
    fun countByOfferIdAndUserId(offerId: Long, userId: Long): Long
}
