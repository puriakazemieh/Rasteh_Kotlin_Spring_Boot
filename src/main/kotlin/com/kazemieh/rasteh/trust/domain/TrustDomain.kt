package com.kazemieh.rasteh.trust.domain

import java.security.MessageDigest
import java.security.SecureRandom

enum class SavedTargetType { SHOP, PRODUCT, OFFER }

enum class ReservationStatus {
    REQUESTED,
    QUOTED,
    CONFIRMED,
    VISITED,
    CANCELLED,
    EXPIRED,
    REJECTED,
}

enum class TrustReviewType {
    VERIFIED_PURCHASE,
    VERIFIED_RESERVATION_OR_VISIT,
    GENERAL,
}

enum class ReviewAppealStatus { NONE, PENDING, ACCEPTED, REJECTED }

enum class ReportTargetType { SHOP, PRODUCT, OFFER, REVIEW, USER }

enum class ReportReason { SPAM, SCAM, WRONG_PRICE, OUT_OF_STOCK, ABUSIVE, OTHER }

enum class ReportStatus { OPEN, IN_REVIEW, RESOLVED, REJECTED, APPEALED }

/**
 * Pure state machine for non-financial quote/reservation lifecycle.
 * Deposit/payment holds are intentionally forbidden before Task 12.
 */
object QuoteReservationStateMachine {
    private val transitions: Map<ReservationStatus, Set<ReservationStatus>> = mapOf(
        ReservationStatus.REQUESTED to setOf(
            ReservationStatus.QUOTED,
            ReservationStatus.CONFIRMED,
            ReservationStatus.REJECTED,
            ReservationStatus.CANCELLED,
            ReservationStatus.EXPIRED,
        ),
        ReservationStatus.QUOTED to setOf(
            ReservationStatus.CONFIRMED,
            ReservationStatus.REJECTED,
            ReservationStatus.CANCELLED,
            ReservationStatus.EXPIRED,
        ),
        ReservationStatus.CONFIRMED to setOf(
            ReservationStatus.VISITED,
            ReservationStatus.CANCELLED,
            ReservationStatus.EXPIRED,
        ),
        ReservationStatus.VISITED to emptySet(),
        ReservationStatus.CANCELLED to emptySet(),
        ReservationStatus.EXPIRED to emptySet(),
        ReservationStatus.REJECTED to emptySet(),
    )

    fun canTransition(from: ReservationStatus, to: ReservationStatus): Boolean =
        transitions[from]?.contains(to) == true

    fun requireTransition(from: ReservationStatus, to: ReservationStatus) {
        require(canTransition(from, to)) { "Invalid reservation transition from $from to $to" }
    }
}

/**
 * Generates and verifies single-use visit/pickup codes without requiring precise location.
 */
object VisitCodeCrypto {
    private val random = SecureRandom()

    fun generateCode(): String = (100000 + random.nextInt(900000)).toString()

    fun hash(code: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(code.trim().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun matches(candidateCode: String, expectedHash: String): Boolean {
        val candidateBytes = hash(candidateCode).toByteArray(Charsets.UTF_8)
        val expectedBytes = expectedHash.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(candidateBytes, expectedBytes)
    }
}

/**
 * Resolves review eligibility without publishing a single blended ranking score.
 */
object ReviewEligibilityResolver {
    fun resolve(
        reviewerUserId: Long,
        shopOwnerUserId: Long?,
        hasVerifiedPurchase: Boolean,
        hasVerifiedVisit: Boolean,
    ): TrustReviewType {
        if (shopOwnerUserId != null && reviewerUserId == shopOwnerUserId) {
            throw IllegalArgumentException("Shop owners cannot review their own shop")
        }
        return when {
            hasVerifiedPurchase -> TrustReviewType.VERIFIED_PURCHASE
            hasVerifiedVisit -> TrustReviewType.VERIFIED_RESERVATION_OR_VISIT
            else -> TrustReviewType.GENERAL
        }
    }
}

/**
 * WVLO (Verified Visit / Lead Outcome) is emitted ONLY for provable outcomes.
 * Raw call or direction taps must never count as WVLO.
 */
object WvloPolicy {
    fun isWvloEvent(eventType: String): Boolean = eventType == "VISIT_VERIFIED"
}
