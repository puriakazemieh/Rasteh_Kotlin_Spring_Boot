package com.kazemieh.rasteh.pilot.domain

enum class VerifiedOutcomeType {
    PURCHASE_COMPLETED,
    PICKUP_CONFIRMED,
    RESERVATION_FULFILLED,
    VERIFIED_VISIT,
    ACCEPTED_QUOTE,
}

data class OutcomeRecord(
    val weekKey: String,
    val consumerHash: String,
    val shopLocationId: Long,
    val outcomeType: VerifiedOutcomeType,
)

data class WvloWeeklyReport(
    val clusterId: Long,
    val weekKey: String,
    val rawOutcomeEvents: Int,
    /** North Star: unique (consumerHash, shopLocationId) pairs with >= 1 verified outcome in weekKey. */
    val uniqueWvloPairs: Int,
)

/**
 * Privacy-safe analytics & North Star WVLO invariants.
 * Never accepts raw PII (email/phone) or unconsented analytics payloads.
 */
object PilotAnalyticsValidator {
    private val phoneLikeRegex = Regex("""(?:\+98|0)?9\d{9}""")

    fun validateEvent(
        schemaVersion: Int,
        eventType: String,
        actorHash: String,
        consentGranted: Boolean,
        idempotencyKey: String,
    ) {
        require(schemaVersion >= 1) { "schemaVersion must be >= 1" }
        require(eventType.isNotBlank()) { "eventType is required" }
        require(idempotencyKey.isNotBlank()) { "idempotencyKey is required" }
        require(consentGranted) { "Analytics event rejected: user consent is required" }
        require(actorHash.length >= 16) { "actorHash must be a pseudonymous hash (>= 16 chars)" }
        require(!actorHash.contains('@') && !phoneLikeRegex.containsMatchIn(actorHash)) {
            "PII detected in actorHash; only pseudonymous hashes are allowed"
        }
    }
}

object WvloCalculator {
    fun computeWeekly(clusterId: Long, weekKey: String, outcomes: List<OutcomeRecord>): WvloWeeklyReport {
        val inWeek = outcomes.filter { it.weekKey == weekKey }
        val uniquePairs = inWeek.map { "${it.consumerHash}:${it.shopLocationId}" }.toSet().size
        return WvloWeeklyReport(
            clusterId = clusterId,
            weekKey = weekKey,
            rawOutcomeEvents = inWeek.size,
            uniqueWvloPairs = uniquePairs,
        )
    }

    fun evaluateReadinessThresholds(
        verifiedActiveShopRatio: Double,
        freshBuyableRatio: Double,
        noResultRatio: Double,
        oosCancelRatio: Double,
        seriousComplaintRatio: Double,
    ): List<String> {
        val gaps = mutableListOf<String>()
        if (verifiedActiveShopRatio < 0.60) gaps += "SUPPLY_DENSITY_BELOW_60_PCT"
        if (freshBuyableRatio < 0.85) gaps += "FRESHNESS_SLA_BELOW_85_PCT"
        if (noResultRatio >= 0.15) gaps += "NO_RESULT_RATE_ABOVE_15_PCT"
        if (oosCancelRatio >= 0.03) gaps += "OOS_CANCEL_RATE_ABOVE_3_PCT"
        if (seriousComplaintRatio >= 0.01) gaps += "SERIOUS_COMPLAINT_RATE_ABOVE_1_PCT"
        return gaps
    }
}
