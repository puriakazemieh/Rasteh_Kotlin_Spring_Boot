package com.kazemieh.rasteh.search.domain

import com.kazemieh.rasteh.canonical.domain.SaleMode
import java.time.OffsetDateTime
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class SearchEntityType { ALL, SHOP, PRODUCT }

enum class SearchRankingReason {
    EXACT_TITLE,
    TITLE_MATCH,
    NEARBY,
    VERIFIED_SHOP,
    FRESH_INVENTORY,
    BUYABLE_AVAILABLE,
    RESERVABLE_AVAILABLE,
    SELLER_HEALTH_HIGH,
    SELLER_HEALTH_PENALTY,
    SPONSORED,
}

data class SearchRequest(
    val query: String? = null,
    val entityType: SearchEntityType = SearchEntityType.ALL,
    val cityId: Long? = null,
    val clusterId: String? = null,
    val mode: SaleMode? = null,
    val freshOnly: Boolean = false,
    val minPriceMinorUnits: Long? = null,
    val maxPriceMinorUnits: Long? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val radiusKm: Double? = null,
    val page: Int = 0,
    val size: Int = 20,
) {
    init {
        require(page >= 0) { "page must not be negative" }
        require(size in 1..50) { "size must be between 1 and 50" }
        require(minPriceMinorUnits == null || minPriceMinorUnits >= 0) { "minPriceMinorUnits must not be negative" }
        require(maxPriceMinorUnits == null || maxPriceMinorUnits >= 0) { "maxPriceMinorUnits must not be negative" }
        if (minPriceMinorUnits != null && maxPriceMinorUnits != null) {
            require(minPriceMinorUnits <= maxPriceMinorUnits) { "minPriceMinorUnits must be <= maxPriceMinorUnits" }
        }
        require((lat == null) == (lng == null)) { "lat and lng must both be provided or both omitted" }
        if (lat != null && lng != null) {
            require(lat in -90.0..90.0) { "lat must be between -90 and 90" }
            require(lng in -180.0..180.0) { "lng must be between -180 and 180" }
        }
        require(radiusKm == null || (radiusKm > 0.0 && radiusKm <= 200.0)) { "radiusKm must be in (0, 200]" }
    }
}

data class SearchResultItem(
    val id: String,
    val entityType: SearchEntityType,
    val title: String,
    val shopLocationId: String,
    val shopName: String,
    val saleMode: SaleMode?,
    val priceMinorUnits: Long?,
    val currency: String = "IRR",
    val availableQuantity: Int,
    val distanceKm: Double?,
    val verified: Boolean,
    val stale: Boolean,
    val lastConfirmedAt: OffsetDateTime?,
    val rankingScore: Double,
    val rankingReasons: List<SearchRankingReason>,
    val sponsored: Boolean = false,
    val canonicalPath: String,
    val legacyShopId: Long? = null,
)

data class SearchResponse(
    val items: List<SearchResultItem>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val queryNormalized: String,
    val zeroResult: Boolean,
    val suggestions: List<String>,
    val sponsoredCount: Int,
)

data class SearchScoreInput(
    val normalizedQuery: String,
    val normalizedTitle: String,
    val distanceKm: Double?,
    val verified: Boolean,
    val stale: Boolean,
    val saleMode: SaleMode?,
    val availableQuantity: Int,
    val sponsored: Boolean = false,
    val sellerHealthDelta: Double = 0.0,
)

data class SearchScoreResult(
    val score: Double,
    val reasons: List<SearchRankingReason>,
)

object SearchScorer {
    const val MAX_SPONSORED_SHARE = 0.2

    fun score(input: SearchScoreInput): SearchScoreResult {
        var score = 0.0
        val reasons = mutableListOf<SearchRankingReason>()

        if (input.normalizedQuery.isNotBlank()) {
            if (input.normalizedTitle == input.normalizedQuery) {
                score += 100.0
                reasons.add(SearchRankingReason.EXACT_TITLE)
            } else if (input.normalizedTitle.contains(input.normalizedQuery)) {
                score += 60.0
                reasons.add(SearchRankingReason.TITLE_MATCH)
            } else {
                val queryTokens = PersianTextNormalizer.tokenize(input.normalizedQuery)
                val matched = queryTokens.count { input.normalizedTitle.contains(it) }
                if (matched > 0) {
                    score += (matched.toDouble() / queryTokens.size.coerceAtLeast(1)) * 40.0
                    reasons.add(SearchRankingReason.TITLE_MATCH)
                }
            }
        }

        if (input.distanceKm != null) {
            if (input.distanceKm <= 2.0) {
                score += 20.0
                reasons.add(SearchRankingReason.NEARBY)
            } else if (input.distanceKm <= 10.0) {
                score += 10.0
                reasons.add(SearchRankingReason.NEARBY)
            }
        }

        if (input.verified) {
            score += 15.0
            reasons.add(SearchRankingReason.VERIFIED_SHOP)
        }

        if (!input.stale) {
            score += 12.0
            reasons.add(SearchRankingReason.FRESH_INVENTORY)
        } else {
            score -= 10.0
        }

        when {
            !input.stale && input.saleMode == SaleMode.BUYABLE && input.availableQuantity > 0 -> {
                score += 10.0
                reasons.add(SearchRankingReason.BUYABLE_AVAILABLE)
            }
            !input.stale && input.saleMode == SaleMode.RESERVABLE -> {
                score += 6.0
                reasons.add(SearchRankingReason.RESERVABLE_AVAILABLE)
            }
        }

        if (input.sellerHealthDelta != 0.0) {
            val bounded = input.sellerHealthDelta.coerceIn(-30.0, 20.0)
            score += bounded
            if (bounded > 0.0) {
                reasons.add(SearchRankingReason.SELLER_HEALTH_HIGH)
            } else {
                reasons.add(SearchRankingReason.SELLER_HEALTH_PENALTY)
            }
        }

        if (input.sponsored) {
            reasons.add(SearchRankingReason.SPONSORED)
        }

        return SearchScoreResult(score = score, reasons = reasons)
    }

    /**
     * Keeps sponsored items explicitly separated and capped so organic relevance is never crowded out.
     */
    fun separateSponsored(results: List<SearchResultItem>, pageSize: Int): List<SearchResultItem> {
        val organic = results.filterNot { it.sponsored }.sortedByDescending { it.rankingScore }
        val maxSponsored = (pageSize * MAX_SPONSORED_SHARE).toInt().coerceAtLeast(1)
        val sponsored = results.filter { it.sponsored }.sortedByDescending { it.rankingScore }.take(maxSponsored)
        return sponsored + organic
    }

    fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}
