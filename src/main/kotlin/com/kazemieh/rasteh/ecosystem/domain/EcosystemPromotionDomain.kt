package com.kazemieh.rasteh.ecosystem.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.math.floor

enum class PlacementType {
    LADDER,
    URGENT,
    FEATURED_SLOT,
}

data class RankedPlacementSlot(
    val offerId: Long,
    val label: String, // "SPONSORED" or "ORGANIC"
)

/**
 * Enforces transparent promotion invariants:
 * - Only verified shops with fresh (!stale) active offers may activate boosts.
 * - Sponsored share NEVER exceeds 20% (MAX_SPONSORED_SHARE = 0.2) and ALWAYS carries the "SPONSORED" label.
 */
object PromotionEligibilityGuard {
    const val MAX_SPONSORED_SHARE = 0.20
    const val SPONSORED_LABEL = "SPONSORED"
    const val ORGANIC_LABEL = "ORGANIC"

    fun requireEligible(shopVerified: Boolean, offerStale: Boolean, offerActive: Boolean) {
        require(shopVerified) { "Unverified shops cannot activate sponsored placements or flash deals" }
        require(!offerStale) { "Stale offers cannot be boosted; refresh inventory freshness first" }
        require(offerActive) { "Inactive offers cannot be boosted" }
    }

    fun mergeWithSponsoredCap(
        organicOfferIds: List<Long>,
        sponsoredOfferIds: List<Long>,
        pageSize: Int,
    ): List<RankedPlacementSlot> {
        val safePageSize = pageSize.coerceAtLeast(1)
        val maxSponsored = floor(safePageSize * MAX_SPONSORED_SHARE).toInt()
        val chosenSponsored = sponsoredOfferIds.distinct().take(maxSponsored)
        val sponsoredSet = chosenSponsored.toSet()
        val chosenOrganic = organicOfferIds.filterNot { it in sponsoredSet }.take(safePageSize - chosenSponsored.size)

        val result = mutableListOf<RankedPlacementSlot>()
        var sIdx = 0
        var oIdx = 0
        while (result.size < safePageSize && (sIdx < chosenSponsored.size || oIdx < chosenOrganic.size)) {
            if (sIdx < chosenSponsored.size && (result.size % 5 == 0 || oIdx >= chosenOrganic.size)) {
                result += RankedPlacementSlot(chosenSponsored[sIdx++], SPONSORED_LABEL)
            } else if (oIdx < chosenOrganic.size) {
                result += RankedPlacementSlot(chosenOrganic[oIdx++], ORGANIC_LABEL)
            }
        }
        return result
    }
}

/**
 * Prevents fake discounts ("تخفیف صوری") by verifying claimed base price and deal price
 * against recorded offer_price_history (Phase 13A) in exact integer IRR minor units.
 */
object AntiFakeDiscountValidator {
    const val MIN_REAL_DISCOUNT_PERCENT = 5

    fun validateAndComputeDiscountPercent(
        claimedBasePriceMinorUnits: Long,
        dealPriceMinorUnits: Long,
        historicalPricesMinorUnits: List<Long>,
    ): Int {
        require(claimedBasePriceMinorUnits > 0L) { "claimedBasePriceMinorUnits must be positive IRR" }
        require(dealPriceMinorUnits > 0L) { "dealPriceMinorUnits must be positive IRR" }
        require(dealPriceMinorUnits < claimedBasePriceMinorUnits) { "dealPriceMinorUnits must be lower than base price" }
        require(historicalPricesMinorUnits.isNotEmpty()) {
            "Historical price evidence (offer_price_history) is required to publish a verified flash deal"
        }

        val sorted = historicalPricesMinorUnits.filter { it > 0L }.sorted()
        require(sorted.isNotEmpty()) { "Valid historical prices are required" }
        val medianHistorical = sorted[sorted.size / 2]

        // Block inflated fake base prices (> historical median)
        require(claimedBasePriceMinorUnits <= medianHistorical) {
            "Fake discount blocked: claimed base price ($claimedBasePriceMinorUnits) exceeds verified historical price ($medianHistorical)"
        }
        // Deal must be genuinely cheaper than historical median
        val realDiscountPct = (((medianHistorical - dealPriceMinorUnits) * 100L) / medianHistorical).toInt()
        require(realDiscountPct >= MIN_REAL_DISCOUNT_PERCENT) {
            "Real discount ($realDiscountPct%) is below minimum $MIN_REAL_DISCOUNT_PERCENT% against verified price history"
        }
        return realDiscountPct
    }
}

/**
 * Least-privilege scope guard for "Kenar Rasteh" ecosystem plugins.
 */
object PartnerScopeGuard {
    val allowedCatalogScopes: Set<String> = setOf(
        "offers:read",
        "offers:write",
        "inventory:sync",
        "orders:read",
        "storefront:read",
        "promotions:read",
    )

    private val random = SecureRandom()

    fun validateScopes(scopes: Collection<String>): List<String> {
        require(scopes.isNotEmpty()) { "At least one explicit scope is required; unscoped access is forbidden" }
        val cleaned = scopes.map { it.trim() }.distinct()
        cleaned.forEach { scope ->
            require(scope != "*" && !scope.endsWith(":*")) { "Wildcard scope '$scope' is forbidden" }
            require(scope in allowedCatalogScopes) { "Unknown or forbidden scope '$scope'" }
        }
        return cleaned
    }

    fun generateClientSecret(): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return "knr_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
