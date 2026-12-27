package com.kazemieh.rasteh.scorecard.domain

import java.time.OffsetDateTime

enum class SellerTier {
    STANDARD,
    TRUSTED,
    TOP_LOCAL,
}

enum class TrustBadgeType {
    PHONE_VERIFIED,
    IDENTITY_VERIFIED,
    PHYSICAL_VERIFIED,
    LICENSE_VERIFIED,
}

enum class GuaranteeReferenceType {
    RESERVATION,
    ORDER,
}

enum class GuaranteeClaimStatus {
    OPEN,
    INVESTIGATING,
    RESOLVED,
    REJECTED,
}

data class SellerHealthMetrics(
    val freshnessSlaRate: Double,
    val responseMedianMinutes: Int,
    val oosCancelRate: Double,
    val verifiedVisits30d: Int,
    val openComplaintsCount: Int,
    val tier: SellerTier,
    val searchScoreDelta: Double,
    val rankingReasons: List<String>,
)

data class PublicTrustBadge(
    val badgeType: String,
    val verifiedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime?,
)

/**
 * Strictly public trust card DTO.
 * NEVER includes raw national ID, license images, or reviewer internal IDs.
 */
data class PublicTrustCardResponse(
    val shopLocationId: Long,
    val tier: SellerTier,
    val freshnessSlaRate: Double,
    val responseMedianMinutes: Int,
    val oosCancelRate: Double,
    val verifiedVisits30d: Int,
    val openComplaintsCount: Int,
    val activeBadges: List<PublicTrustBadge>,
    val rankingReasons: List<String>,
    val computedAt: OffsetDateTime,
)

object SellerScorecardCalculator {
    fun compute(
        freshOffersCount: Int,
        totalOffersCount: Int,
        responseMedianMinutes: Int,
        oosCancelCount: Int,
        totalOrdersCount: Int,
        verifiedVisits30d: Int,
        openComplaintsCount: Int,
    ): SellerHealthMetrics {
        val freshnessRate = if (totalOffersCount <= 0) 0.0 else {
            (freshOffersCount.coerceIn(0, totalOffersCount).toDouble() / totalOffersCount.toDouble())
        }
        val oosRate = if (totalOrdersCount <= 0) 0.0 else {
            (oosCancelCount.coerceIn(0, totalOrdersCount).toDouble() / totalOrdersCount.toDouble())
        }
        val safeResponse = responseMedianMinutes.coerceAtLeast(0)
        val safeVisits = verifiedVisits30d.coerceAtLeast(0)
        val safeComplaints = openComplaintsCount.coerceAtLeast(0)

        val tier = when {
            freshnessRate >= 0.90 && oosRate <= 0.03 && safeComplaints == 0 && safeVisits >= 10 -> SellerTier.TOP_LOCAL
            freshnessRate >= 0.75 && oosRate <= 0.08 && safeComplaints <= 1 -> SellerTier.TRUSTED
            else -> SellerTier.STANDARD
        }

        var delta = 0.0
        val reasons = mutableListOf<String>()
        if (freshnessRate >= 0.90) {
            delta += 12.0
            reasons += "FRESHNESS_SLA_HIGH"
        }
        if (safeResponse in 1..15) {
            delta += 6.0
            reasons += "FAST_RESPONSE"
        }
        if (oosRate > 0.10) {
            delta -= 15.0
            reasons += "HIGH_OOS_CANCEL_PENALTY"
        }
        if (safeComplaints > 0) {
            delta -= (safeComplaints * 10.0).coerceAtMost(30.0)
            reasons += "OPEN_GUARANTEE_COMPLAINTS_PENALTY"
        }

        return SellerHealthMetrics(
            freshnessSlaRate = freshnessRate,
            responseMedianMinutes = safeResponse,
            oosCancelRate = oosRate,
            verifiedVisits30d = safeVisits,
            openComplaintsCount = safeComplaints,
            tier = tier,
            searchScoreDelta = delta,
            rankingReasons = reasons,
        )
    }
}
