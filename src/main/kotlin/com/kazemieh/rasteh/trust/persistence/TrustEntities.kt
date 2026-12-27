package com.kazemieh.rasteh.trust.persistence

import com.kazemieh.rasteh.trust.domain.ReportReason
import com.kazemieh.rasteh.trust.domain.ReportStatus
import com.kazemieh.rasteh.trust.domain.ReportTargetType
import com.kazemieh.rasteh.trust.domain.ReservationStatus
import com.kazemieh.rasteh.trust.domain.ReviewAppealStatus
import com.kazemieh.rasteh.trust.domain.SavedTargetType
import com.kazemieh.rasteh.trust.domain.TrustReviewType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "saved_items")
class SavedItemEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) var userId: Long = 0,
    @Enumerated(EnumType.STRING) @Column(name = "target_type", nullable = false, length = 16) var targetType: SavedTargetType = SavedTargetType.SHOP,
    @Column(name = "target_id", nullable = false, length = 120) var targetId: String = "",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "shop_follows")
class ShopFollowEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) var userId: Long = 0,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: UUID = UUID.randomUUID(),
    @Column(name = "notify_price_drop", nullable = false) var notifyPriceDrop: Boolean = true,
    @Column(name = "notify_restock", nullable = false) var notifyRestock: Boolean = true,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "quote_reservations")
class QuoteReservationEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "offer_id", nullable = false) var offerId: UUID = UUID.randomUUID(),
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) var userId: Long = 0,
    @Column(nullable = false) var quantity: Int = 1,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) var status: ReservationStatus = ReservationStatus.REQUESTED,
    @Column(name = "merchant_note", columnDefinition = "text") var merchantNote: String? = null,
    @Column(name = "expires_at", nullable = false) var expiresAt: OffsetDateTime = OffsetDateTime.now().plusHours(24),
    @Column(name = "visit_code_hash", length = 64) var visitCodeHash: String? = null,
    @Column(name = "visit_code_used_at") var visitCodeUsedAt: OffsetDateTime? = null,
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 120) var idempotencyKey: String = "",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "trust_reviews")
class TrustReviewEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) var userId: Long = 0,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: UUID = UUID.randomUUID(),
    @Column(name = "product_id") var productId: UUID? = null,
    @Column(name = "reservation_id") var reservationId: UUID? = null,
    @Enumerated(EnumType.STRING) @Column(name = "review_type", nullable = false, length = 32) var reviewType: TrustReviewType = TrustReviewType.GENERAL,
    @Column(nullable = false) var rating: Int = 5,
    @Column(columnDefinition = "text") var comment: String? = null,
    @Column(name = "merchant_reply", columnDefinition = "text") var merchantReply: String? = null,
    @Enumerated(EnumType.STRING) @Column(name = "appeal_status", nullable = false, length = 20) var appealStatus: ReviewAppealStatus = ReviewAppealStatus.NONE,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "moderation_reports")
class ModerationReportEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "reporter_user_id", nullable = false) var reporterUserId: Long = 0,
    @Enumerated(EnumType.STRING) @Column(name = "target_type", nullable = false, length = 16) var targetType: ReportTargetType = ReportTargetType.SHOP,
    @Column(name = "target_id", nullable = false, length = 120) var targetId: String = "",
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 32) var reason: ReportReason = ReportReason.OTHER,
    @Column(columnDefinition = "text") var detail: String? = null,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var status: ReportStatus = ReportStatus.OPEN,
    @Column(name = "audit_note", columnDefinition = "text") var auditNote: String? = null,
    @Column(name = "reviewed_by_user_id") var reviewedByUserId: Long? = null,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "trust_events")
class TrustEventEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "event_type", nullable = false, length = 48) var eventType: String = "",
    @Column(name = "user_id") var userId: Long? = null,
    @Column(name = "shop_location_id") var shopLocationId: UUID? = null,
    @Column(name = "reservation_id") var reservationId: UUID? = null,
    @Column(nullable = false) var wvlo: Boolean = false,
    @Column(name = "payload_json", columnDefinition = "jsonb") var payloadJson: String = "{}",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

interface SavedItemRepository : JpaRepository<SavedItemEntity, UUID> {
    fun findByUserIdAndTargetTypeAndTargetId(userId: Long, targetType: SavedTargetType, targetId: String): SavedItemEntity?
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<SavedItemEntity>
}

interface ShopFollowRepository : JpaRepository<ShopFollowEntity, UUID> {
    fun findByUserIdAndShopLocationId(userId: Long, shopLocationId: UUID): ShopFollowEntity?
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<ShopFollowEntity>
}

interface QuoteReservationRepository : JpaRepository<QuoteReservationEntity, UUID> {
    fun findByIdempotencyKey(idempotencyKey: String): QuoteReservationEntity?
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<QuoteReservationEntity>
    fun findAllByStatusInAndExpiresAtBefore(statuses: List<ReservationStatus>, now: OffsetDateTime): List<QuoteReservationEntity>
}

interface TrustReviewRepository : JpaRepository<TrustReviewEntity, UUID> {
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<TrustReviewEntity>
    fun findAllByShopLocationIdOrderByCreatedAtDesc(shopLocationId: UUID): List<TrustReviewEntity>
    fun findByUserIdAndShopLocationIdAndReviewType(userId: Long, shopLocationId: UUID, reviewType: TrustReviewType): TrustReviewEntity?
}

interface ModerationReportRepository : JpaRepository<ModerationReportEntity, UUID> {
    fun findAllByReporterUserIdOrderByCreatedAtDesc(reporterUserId: Long): List<ModerationReportEntity>
    fun findAllByStatusOrderByCreatedAtAsc(status: ReportStatus): List<ModerationReportEntity>
}

interface TrustEventRepository : JpaRepository<TrustEventEntity, UUID>
