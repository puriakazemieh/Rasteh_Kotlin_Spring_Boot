package com.kazemieh.rasteh.trust.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.MerchantOrganizationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.trust.domain.QuoteReservationStateMachine
import com.kazemieh.rasteh.trust.domain.ReportReason
import com.kazemieh.rasteh.trust.domain.ReportStatus
import com.kazemieh.rasteh.trust.domain.ReportTargetType
import com.kazemieh.rasteh.trust.domain.ReservationStatus
import com.kazemieh.rasteh.trust.domain.ReviewAppealStatus
import com.kazemieh.rasteh.trust.domain.ReviewEligibilityResolver
import com.kazemieh.rasteh.trust.domain.SavedTargetType
import com.kazemieh.rasteh.trust.domain.TrustReviewType
import com.kazemieh.rasteh.trust.domain.VisitCodeCrypto
import com.kazemieh.rasteh.trust.domain.WvloPolicy
import com.kazemieh.rasteh.trust.persistence.ModerationReportEntity
import com.kazemieh.rasteh.trust.persistence.ModerationReportRepository
import com.kazemieh.rasteh.trust.persistence.QuoteReservationEntity
import com.kazemieh.rasteh.trust.persistence.QuoteReservationRepository
import com.kazemieh.rasteh.trust.persistence.SavedItemEntity
import com.kazemieh.rasteh.trust.persistence.SavedItemRepository
import com.kazemieh.rasteh.trust.persistence.ShopFollowEntity
import com.kazemieh.rasteh.trust.persistence.ShopFollowRepository
import com.kazemieh.rasteh.trust.persistence.TrustEventEntity
import com.kazemieh.rasteh.trust.persistence.TrustEventRepository
import com.kazemieh.rasteh.trust.persistence.TrustReviewEntity
import com.kazemieh.rasteh.trust.persistence.TrustReviewRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.util.UUID

data class ReservationCreatedResult(
    val reservation: QuoteReservationEntity,
    val visitCode: String?,
)

data class FollowedShop(
    val id: UUID,
    val shopLocationId: UUID,
    val notifyPriceDrop: Boolean,
    val notifyRestock: Boolean,
    val shopName: String?,
    val userId: Long,
    val createdAt: OffsetDateTime?,
)

data class ActivityItem(
    val id: String,
    val kind: String,
    val status: String,
    val title: String,
    val shopLocationId: String?,
    val createdAt: OffsetDateTime?,
    val reviewText: String? = null,
    val merchantReply: String? = null,
    val shopName: String? = null,
)

@Service
class TrustService(
    private val savedItemRepository: SavedItemRepository,
    private val shopFollowRepository: ShopFollowRepository,
    private val reservationRepository: QuoteReservationRepository,
    private val reviewRepository: TrustReviewRepository,
    private val reportRepository: ModerationReportRepository,
    private val trustEventRepository: TrustEventRepository,
    private val shopOfferRepository: ShopOfferRepository,
    private val shopLocationRepository: CanonicalShopLocationRepository,
    private val merchantOrganizationRepository: MerchantOrganizationRepository,
) {
    @Transactional
    fun saveItem(userId: Long, targetType: SavedTargetType, targetId: String): SavedItemEntity {
        val cleanId = targetId.trim()
        require(cleanId.isNotEmpty()) { "targetId must not be blank" }
        return savedItemRepository.findByUserIdAndTargetTypeAndTargetId(userId, targetType, cleanId)
            ?: savedItemRepository.save(SavedItemEntity(userId = userId, targetType = targetType, targetId = cleanId))
    }

    @Transactional
    fun unsaveItem(userId: Long, targetType: SavedTargetType, targetId: String) {
        savedItemRepository.findByUserIdAndTargetTypeAndTargetId(userId, targetType, targetId.trim())
            ?.let(savedItemRepository::delete)
    }

    fun listSaved(userId: Long): List<SavedItemEntity> = savedItemRepository.findAllByUserIdOrderByCreatedAtDesc(userId)

    @Transactional
    fun followShop(
        userId: Long,
        shopLocationId: UUID,
        notifyPriceDrop: Boolean = true,
        notifyRestock: Boolean = true,
    ): ShopFollowEntity {
        return shopFollowRepository.findByUserIdAndShopLocationId(userId, shopLocationId)?.apply {
            this.notifyPriceDrop = notifyPriceDrop
            this.notifyRestock = notifyRestock
            shopFollowRepository.save(this)
        } ?: shopFollowRepository.save(
            ShopFollowEntity(
                userId = userId,
                shopLocationId = shopLocationId,
                notifyPriceDrop = notifyPriceDrop,
                notifyRestock = notifyRestock,
            ),
        )
    }

    @Transactional
    fun unfollowShop(userId: Long, shopLocationId: UUID) {
        shopFollowRepository.findByUserIdAndShopLocationId(userId, shopLocationId)
            ?.let(shopFollowRepository::delete)
    }

    @Transactional(readOnly = true)
    fun listFollows(userId: Long): List<FollowedShop> {
        val follows = shopFollowRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
        val names = shopLocationRepository.findAllById(follows.map { it.shopLocationId }).associate { it.id to it.name }
        return follows.map {
            FollowedShop(it.id, it.shopLocationId, it.notifyPriceDrop, it.notifyRestock, names[it.shopLocationId], it.userId, it.createdAt)
        }
    }

    @Transactional
    fun createReservation(
        userId: Long,
        offerId: UUID,
        quantity: Int,
        idempotencyKey: String,
        ttlHours: Long = 24,
    ): ReservationCreatedResult {
        require(quantity > 0) { "quantity must be positive" }
        require(idempotencyKey.isNotBlank()) { "idempotencyKey must not be blank" }
        reservationRepository.findByIdempotencyKey(idempotencyKey)?.let {
            return ReservationCreatedResult(reservation = it, visitCode = null)
        }

        val offer = shopOfferRepository.findById(offerId).orElseThrow { NoSuchElementException("Offer not found") }
        require(offer.active && !offer.stale) { "Offer is not currently available for reservation" }

        val code = VisitCodeCrypto.generateCode()
        val saved = reservationRepository.save(
            QuoteReservationEntity(
                offerId = offer.id,
                shopLocationId = offer.shopLocationId,
                userId = userId,
                quantity = quantity,
                status = ReservationStatus.REQUESTED,
                expiresAt = OffsetDateTime.now().plusHours(ttlHours.coerceIn(1, 72)),
                visitCodeHash = VisitCodeCrypto.hash(code),
                idempotencyKey = idempotencyKey.trim(),
            ),
        )
        emitEvent("RESERVATION_REQUESTED", userId, saved.shopLocationId, saved.id)
        return ReservationCreatedResult(reservation = saved, visitCode = code)
    }

    @Transactional
    fun transitionReservation(
        actorUserId: Long,
        reservationId: UUID,
        targetStatus: ReservationStatus,
        merchantNote: String? = null,
    ): QuoteReservationEntity {
        val reservation = reservationRepository.findById(reservationId)
            .orElseThrow { NoSuchElementException("Reservation not found") }
        val isConsumerCancel = targetStatus == ReservationStatus.CANCELLED && reservation.userId == actorUserId
        if (!isConsumerCancel) {
            val ownerId = resolveShopOwnerId(reservation.shopLocationId)
            if (ownerId != actorUserId) {
                throw SecurityException("Only the shop owner may update this reservation")
            }
        }
        QuoteReservationStateMachine.requireTransition(reservation.status, targetStatus)
        reservation.status = targetStatus
        if (merchantNote != null) reservation.merchantNote = merchantNote.take(500)
        return reservationRepository.save(reservation)
    }

    @Transactional
    fun verifyVisitCode(
        merchantUserId: Long,
        reservationId: UUID,
        candidateCode: String,
    ): QuoteReservationEntity {
        val reservation = reservationRepository.findById(reservationId)
            .orElseThrow { NoSuchElementException("Reservation not found") }
        val ownerId = resolveShopOwnerId(reservation.shopLocationId)
        if (ownerId != merchantUserId) {
            throw SecurityException("Only the shop owner may verify this visit code")
        }
        require(reservation.visitCodeUsedAt == null) { "Visit code has already been used" }
        val expectedHash = reservation.visitCodeHash ?: throw IllegalStateException("No visit code configured")
        require(VisitCodeCrypto.matches(candidateCode, expectedHash)) { "Invalid visit code" }
        QuoteReservationStateMachine.requireTransition(reservation.status, ReservationStatus.VISITED)

        reservation.status = ReservationStatus.VISITED
        reservation.visitCodeUsedAt = OffsetDateTime.now()
        val saved = reservationRepository.save(reservation)
        emitEvent("VISIT_VERIFIED", saved.userId, saved.shopLocationId, saved.id)
        return saved
    }

    @Transactional
    fun expireOverdueReservations(now: OffsetDateTime = OffsetDateTime.now()): Int {
        val overdue = reservationRepository.findAllByStatusInAndExpiresAtBefore(
            listOf(ReservationStatus.REQUESTED, ReservationStatus.QUOTED, ReservationStatus.CONFIRMED),
            now,
        )
        overdue.forEach { it.status = ReservationStatus.EXPIRED }
        if (overdue.isNotEmpty()) reservationRepository.saveAll(overdue)
        return overdue.size
    }

    @Transactional
    fun createReview(
        userId: Long,
        shopLocationId: UUID,
        productId: UUID?,
        reservationId: UUID?,
        rating: Int,
        comment: String?,
    ): TrustReviewEntity {
        require(rating in 1..5) { "rating must be between 1 and 5" }
        val ownerId = resolveShopOwnerId(shopLocationId)
        val hasVerifiedVisit = reservationId != null && reservationRepository.findById(reservationId)
            .map { it.userId == userId && it.shopLocationId == shopLocationId && it.status == ReservationStatus.VISITED }
            .orElse(false)

        val reviewType = ReviewEligibilityResolver.resolve(
            reviewerUserId = userId,
            shopOwnerUserId = ownerId,
            hasVerifiedPurchase = false,
            hasVerifiedVisit = hasVerifiedVisit,
        )

        reviewRepository.findByUserIdAndShopLocationIdAndReviewType(userId, shopLocationId, reviewType)
            ?.let { throw IllegalStateException("Duplicate review for this shop and verification tier") }

        return reviewRepository.save(
            TrustReviewEntity(
                userId = userId,
                shopLocationId = shopLocationId,
                productId = productId,
                reservationId = if (hasVerifiedVisit) reservationId else null,
                reviewType = reviewType,
                rating = rating,
                comment = comment?.take(2000),
            ),
        )
    }

    @Transactional
    fun replyToReview(merchantUserId: Long, reviewId: UUID, reply: String): TrustReviewEntity {
        val review = reviewRepository.findById(reviewId).orElseThrow { NoSuchElementException("Review not found") }
        if (resolveShopOwnerId(review.shopLocationId) != merchantUserId) {
            throw SecurityException("Only the shop owner may reply to this review")
        }
        review.merchantReply = reply.trim().take(1000)
        return reviewRepository.save(review)
    }

    @Transactional
    fun appealReview(actorUserId: Long, reviewId: UUID): TrustReviewEntity {
        val review = reviewRepository.findById(reviewId).orElseThrow { NoSuchElementException("Review not found") }
        val ownerId = resolveShopOwnerId(review.shopLocationId)
        if (actorUserId != ownerId && actorUserId != review.userId) {
            throw SecurityException("Not authorized to appeal this review")
        }
        review.appealStatus = ReviewAppealStatus.PENDING
        return reviewRepository.save(review)
    }

    @Transactional
    fun submitReport(
        reporterUserId: Long,
        targetType: ReportTargetType,
        targetId: String,
        reason: ReportReason,
        detail: String?,
    ): ModerationReportEntity {
        val cleanTarget = targetId.trim()
        require(cleanTarget.isNotEmpty()) { "targetId must not be blank" }
        val saved = reportRepository.save(
            ModerationReportEntity(
                reporterUserId = reporterUserId,
                targetType = targetType,
                targetId = cleanTarget.take(120),
                reason = reason,
                detail = detail?.take(2000),
                status = ReportStatus.OPEN,
            ),
        )
        emitEvent("REPORT_SUBMITTED", reporterUserId, null, null)
        return saved
    }

    @Transactional
    fun moderateReport(
        adminUserId: Long,
        reportId: UUID,
        status: ReportStatus,
        auditNote: String,
    ): ModerationReportEntity {
        require(auditNote.isNotBlank()) { "auditNote is required for moderation decisions" }
        val report = reportRepository.findById(reportId).orElseThrow { NoSuchElementException("Report not found") }
        report.status = status
        report.auditNote = auditNote.trim().take(1000)
        report.reviewedByUserId = adminUserId
        return reportRepository.save(report)
    }

    fun recordHighIntentEvent(userId: Long?, shopLocationId: UUID?, eventType: String) {
        val safeType = eventType.uppercase().take(48)
        require(safeType != "VISIT_VERIFIED") { "VISIT_VERIFIED can only be emitted by verifyVisitCode" }
        emitEvent(safeType, userId, shopLocationId, null)
    }

    @Transactional(readOnly = true)
    fun getConsumerActivity(userId: Long, page: Int = 0, size: Int = 20, kind: String? = null): List<ActivityItem> {
        val safePage = page.coerceAtLeast(0)
        val safeSize = size.coerceIn(1, 50)
        val items = buildList {
            if (kind == null || kind == "RESERVATION") reservationRepository.findAllByUserIdOrderByCreatedAtDesc(userId).forEach {
                add(ActivityItem("reservation:${it.id}", "RESERVATION", it.status.name, "رزرو / استعلام (${it.quantity} عدد)", it.shopLocationId.toString(), it.createdAt))
            }
            if (kind == null || kind == "REVIEW") {
                val reviews = reviewRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
                reviews.forEach {
                    add(ActivityItem("review:${it.id}", "REVIEW", it.reviewType.name, "نظر (${it.rating}/5)",
                        it.shopLocationId.toString(), it.createdAt, it.comment, it.merchantReply))
                }
            }
            if (kind == null || kind == "REPORT") reportRepository.findAllByReporterUserIdOrderByCreatedAtDesc(userId).forEach {
                add(ActivityItem("report:${it.id}", "REPORT", it.status.name, "گزارش (${it.reason.name})", null, it.createdAt))
            }
        }.sortedByDescending { it.createdAt }
        val from = (safePage.toLong() * safeSize).coerceAtMost(items.size.toLong()).toInt()
        val to = (from + safeSize).coerceAtMost(items.size)
        val pageItems = items.subList(from, to)
        val reviewShopIds = pageItems.filter { it.kind == "REVIEW" }.mapNotNull { it.shopLocationId?.let(UUID::fromString) }
        if (reviewShopIds.isEmpty()) return pageItems
        val names = shopLocationRepository.findAllById(reviewShopIds).associate { it.id.toString() to it.name }
        return pageItems.map { if (it.kind == "REVIEW") it.copy(shopName = names[it.shopLocationId]) else it }
    }

    private fun resolveShopOwnerId(shopLocationId: UUID): Long? {
        val shop = shopLocationRepository.findById(shopLocationId).orElse(null) ?: return null
        return merchantOrganizationRepository.findById(shop.merchantOrganizationId).map { it.ownerUserId }.orElse(null)
    }

    private fun emitEvent(eventType: String, userId: Long?, shopLocationId: UUID?, reservationId: UUID?) {
        runCatching {
            trustEventRepository.save(
                TrustEventEntity(
                    eventType = eventType,
                    userId = userId,
                    shopLocationId = shopLocationId,
                    reservationId = reservationId,
                    wvlo = WvloPolicy.isWvloEvent(eventType),
                ),
            )
        }
    }
}
