package com.kazemieh.rasteh.scorecard.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "seller_health_snapshots")
class SellerHealthSnapshotEntity(
    @Id
    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "freshness_sla_rate", nullable = false)
    var freshnessSlaRate: Double = 0.0,

    @Column(name = "response_median_minutes", nullable = false)
    var responseMedianMinutes: Int = 60,

    @Column(name = "oos_cancel_rate", nullable = false)
    var oosCancelRate: Double = 0.0,

    @Column(name = "verified_visits_30d", nullable = false)
    var verifiedVisits30d: Int = 0,

    @Column(name = "open_complaints_count", nullable = false)
    var openComplaintsCount: Int = 0,

    @Column(name = "tier", nullable = false, length = 32)
    var tier: String = "STANDARD",

    @Column(name = "computed_at", nullable = false)
    var computedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "shop_trust_badges")
class ShopTrustBadgeEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "badge_type", nullable = false, length = 32)
    var badgeType: String = "",

    @Column(name = "verified_at", nullable = false)
    var verifiedAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "expires_at")
    var expiresAt: OffsetDateTime? = null,

    @Column(name = "reviewer_user_id", nullable = false)
    var reviewerUserId: Long = 0,
)

@Entity
@Table(name = "guarantee_claims")
class GuaranteeClaimEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "user_id", nullable = false)
    var userId: Long = 0,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "reference_type", nullable = false, length = 32)
    var referenceType: String = "RESERVATION",

    @Column(name = "reference_id", nullable = false)
    var referenceId: Long = 0,

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    var reason: String = "",

    @Column(name = "status", nullable = false, length = 32)
    var status: String = "OPEN",

    @Column(name = "resolution_note", nullable = false, columnDefinition = "TEXT")
    var resolutionNote: String = "",

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

interface SellerHealthSnapshotRepository : JpaRepository<SellerHealthSnapshotEntity, Long>

interface ShopTrustBadgeRepository : JpaRepository<ShopTrustBadgeEntity, Long> {
    fun findAllByShopLocationId(shopLocationId: Long): List<ShopTrustBadgeEntity>
    fun findByShopLocationIdAndBadgeType(shopLocationId: Long, badgeType: String): ShopTrustBadgeEntity?
}

interface GuaranteeClaimRepository : JpaRepository<GuaranteeClaimEntity, Long> {
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<GuaranteeClaimEntity>
    fun countByShopLocationIdAndStatusIn(shopLocationId: Long, statuses: Collection<String>): Long
}
