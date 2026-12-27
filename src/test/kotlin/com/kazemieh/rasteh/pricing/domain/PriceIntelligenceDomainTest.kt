package com.kazemieh.rasteh.pricing.domain

import com.kazemieh.rasteh.canonical.domain.SaleMode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

class PriceIntelligenceDomainTest {
    @Test
    fun `never marks stale or bait outlier offer as best available`() {
        val productId = UUID.randomUUID()
        val staleCheapest = UUID.randomUUID()
        val baitOutlier = UUID.randomUUID()
        val fairBest = UUID.randomUUID()
        val fairMid = UUID.randomUUID()
        val fairHigh = UUID.randomUUID()

        val response = PriceIntelligenceEngine.compare(
            productId = productId,
            offers = listOf(
                ComparableOfferInput(staleCheapest, productId, UUID.randomUUID(), "کهنه", SaleMode.BUYABLE, 100_000L, 2, stale = true, null, 1.0),
                ComparableOfferInput(baitOutlier, productId, UUID.randomUUID(), "فریبنده", SaleMode.BUYABLE, 10_000L, 5, stale = false, null, 2.0),
                ComparableOfferInput(fairBest, productId, UUID.randomUUID(), "بهترین واقعی", SaleMode.BUYABLE, 900_000L, 5, stale = false, null, 1.5),
                ComparableOfferInput(fairMid, productId, UUID.randomUUID(), "متوسط", SaleMode.BUYABLE, 1_000_000L, 5, stale = false, null, 1.2),
                ComparableOfferInput(fairHigh, productId, UUID.randomUUID(), "گران", SaleMode.BUYABLE, 1_100_000L, 5, stale = false, null, 0.5),
            ),
        )

        assertThat(response.bestFreshPriceMinorUnits).isEqualTo(900_000L)
        assertThat(response.offers.first().offerId).isEqualTo("offer:$fairBest")
        assertThat(response.offers.first().bestAvailable).isTrue()
        assertThat(response.offers.first { it.offerId == "offer:$baitOutlier" }.outlierPrice).isTrue()
        assertThat(response.offers.first { it.offerId == "offer:$baitOutlier" }.bestAvailable).isFalse()
        assertThat(response.offers.first { it.offerId == "offer:$staleCheapest" }.bestAvailable).isFalse()
    }

    @Test
    fun `aggregates exact integer daily min avg max without floating point`() {
        val t1 = OffsetDateTime.parse("2026-12-25T10:00:00Z")
        val t2 = OffsetDateTime.parse("2026-12-25T15:00:00Z")
        val t3 = OffsetDateTime.parse("2026-12-26T09:00:00Z")

        val points = PriceIntelligenceEngine.aggregateDailyHistory(
            listOf(
                PriceSample(1_000_000L, t1),
                PriceSample(1_200_000L, t2),
                PriceSample(950_000L, t3),
            ),
        )

        assertThat(points).hasSize(2)
        assertThat(points[0]).isEqualTo(DailyPricePoint(LocalDate.of(2026, 12, 25), 1_000_000L, 1_100_000L, 1_200_000L, 2))
        assertThat(points[1]).isEqualTo(DailyPricePoint(LocalDate.of(2026, 12, 26), 950_000L, 950_000L, 950_000L, 1))
    }
}
