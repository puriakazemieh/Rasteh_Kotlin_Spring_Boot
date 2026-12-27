package com.kazemieh.rasteh.pricing.domain

import com.kazemieh.rasteh.canonical.domain.SaleMode
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

data class ComparableOfferInput(
    val offerId: UUID,
    val productId: UUID,
    val shopLocationId: UUID,
    val shopName: String,
    val saleMode: SaleMode,
    val priceMinorUnits: Long?,
    val availableQuantity: Int,
    val stale: Boolean,
    val lastConfirmedAt: OffsetDateTime?,
    val distanceKm: Double?,
)

data class ComparedOfferView(
    val offerId: String,
    val shopLocationId: String,
    val shopName: String,
    val saleMode: SaleMode,
    val priceMinorUnits: Long?,
    val currency: String = "IRR",
    val availableQuantity: Int,
    val stale: Boolean,
    val outlierPrice: Boolean,
    val bestAvailable: Boolean,
    val lastConfirmedAt: OffsetDateTime?,
    val distanceKm: Double?,
)

data class ProductComparisonResponse(
    val productId: String,
    val bestFreshPriceMinorUnits: Long?,
    val currency: String = "IRR",
    val offers: List<ComparedOfferView>,
)

data class DailyPricePoint(
    val date: LocalDate,
    val minMinorUnits: Long,
    val avgMinorUnits: Long,
    val maxMinorUnits: Long,
    val sampleCount: Int,
)

data class PriceSample(
    val priceMinorUnits: Long,
    val recordedAt: OffsetDateTime,
)

/**
 * Pure exact-integer (Long IRR) price comparison, outlier detection, and daily aggregation.
 * Never uses Float/Double for money. Never marks a stale or outlier offer as best available.
 */
object PriceIntelligenceEngine {
    /**
     * Flags suspiciously low bait prices (< 35% of median fresh price when >= 3 fresh priced offers exist).
     */
    fun detectOutlierOfferIds(offers: List<ComparableOfferInput>): Set<UUID> {
        val freshPriced = offers.filter { !it.stale && it.priceMinorUnits != null && it.priceMinorUnits > 0L }
        if (freshPriced.size < 3) return emptySet()

        val sortedPrices = freshPriced.map { it.priceMinorUnits!! }.sorted()
        val median = sortedPrices[sortedPrices.size / 2]
        val lowThreshold = (median * 35L) / 100L
        return freshPriced
            .filter { it.priceMinorUnits!! < lowThreshold }
            .map { it.offerId }
            .toSet()
    }

    fun compare(productId: UUID, offers: List<ComparableOfferInput>): ProductComparisonResponse {
        val outliers = detectOutlierOfferIds(offers)
        val bestOffer = offers
            .filter { !it.stale && it.priceMinorUnits != null && it.priceMinorUnits > 0L && it.offerId !in outliers }
            .minByOrNull { it.priceMinorUnits!! }

        val sorted = offers.sortedWith(
            compareBy<ComparableOfferInput>(
                { it.stale },
                { it.offerId in outliers },
                { it.priceMinorUnits == null },
                { it.priceMinorUnits ?: Long.MAX_VALUE },
                { it.distanceKm ?: Double.MAX_VALUE },
            ),
        )

        val views = sorted.map { offer ->
            val isOutlier = offer.offerId in outliers
            ComparedOfferView(
                offerId = "offer:${offer.offerId}",
                shopLocationId = "shop-location:${offer.shopLocationId}",
                shopName = offer.shopName,
                saleMode = offer.saleMode,
                priceMinorUnits = offer.priceMinorUnits,
                availableQuantity = offer.availableQuantity.coerceAtLeast(0),
                stale = offer.stale,
                outlierPrice = isOutlier,
                bestAvailable = bestOffer != null && offer.offerId == bestOffer.offerId,
                lastConfirmedAt = offer.lastConfirmedAt,
                distanceKm = offer.distanceKm,
            )
        }

        return ProductComparisonResponse(
            productId = "product:$productId",
            bestFreshPriceMinorUnits = bestOffer?.priceMinorUnits,
            offers = views,
        )
    }

    fun aggregateDailyHistory(samples: List<PriceSample>): List<DailyPricePoint> {
        if (samples.isEmpty()) return emptyList()
        return samples
            .groupBy { it.recordedAt.withOffsetSameInstant(ZoneOffset.UTC).toLocalDate() }
            .toSortedMap()
            .map { (date, daySamples) ->
                val prices = daySamples.map { it.priceMinorUnits }
                val sum = prices.fold(0L) { acc, v -> Math.addExact(acc, v) }
                DailyPricePoint(
                    date = date,
                    minMinorUnits = prices.min(),
                    avgMinorUnits = sum / prices.size,
                    maxMinorUnits = prices.max(),
                    sampleCount = prices.size,
                )
            }
    }

    fun alertDailyDedupeKey(userId: Long, productId: UUID, day: LocalDate): String =
        "price-drop:$userId:$productId:$day"
}
