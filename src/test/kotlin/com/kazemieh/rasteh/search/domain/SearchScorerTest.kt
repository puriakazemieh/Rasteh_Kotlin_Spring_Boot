package com.kazemieh.rasteh.search.domain

import com.kazemieh.rasteh.canonical.domain.SaleMode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class SearchScorerTest {
    @Test
    fun `fresh exact buyable match outranks stale partial match with explicit reasons`() {
        val fresh = SearchScorer.score(
            SearchScoreInput(
                normalizedQuery = "لامپ led",
                normalizedTitle = "لامپ led",
                distanceKm = 1.2,
                verified = true,
                stale = false,
                saleMode = SaleMode.BUYABLE,
                availableQuantity = 5,
            ),
        )
        val stale = SearchScorer.score(
            SearchScoreInput(
                normalizedQuery = "لامپ led",
                normalizedTitle = "لامپ رشته ای",
                distanceKm = 15.0,
                verified = false,
                stale = true,
                saleMode = SaleMode.SHOWCASE,
                availableQuantity = 0,
            ),
        )

        assertThat(fresh.score).isGreaterThan(stale.score)
        assertThat(fresh.reasons).containsExactly(
            SearchRankingReason.EXACT_TITLE,
            SearchRankingReason.NEARBY,
            SearchRankingReason.VERIFIED_SHOP,
            SearchRankingReason.FRESH_INVENTORY,
            SearchRankingReason.BUYABLE_AVAILABLE,
        )
        assertThat(stale.reasons).containsExactly(SearchRankingReason.TITLE_MATCH)
    }

    @Test
    fun `sponsored items are separated and capped at max share`() {
        val items = (1..5).map { idx ->
            SearchResultItem(
                id = "sponsored:$idx",
                entityType = SearchEntityType.PRODUCT,
                title = "S$idx",
                shopLocationId = "shop:1",
                shopName = "Shop",
                saleMode = SaleMode.SHOWCASE,
                priceMinorUnits = null,
                availableQuantity = 0,
                distanceKm = null,
                verified = true,
                stale = false,
                lastConfirmedAt = null,
                rankingScore = 50.0 + idx,
                rankingReasons = listOf(SearchRankingReason.SPONSORED),
                sponsored = true,
                canonicalPath = "/p/products/$idx",
            )
        } + listOf(
            SearchResultItem(
                id = "organic:1",
                entityType = SearchEntityType.PRODUCT,
                title = "O1",
                shopLocationId = "shop:1",
                shopName = "Shop",
                saleMode = SaleMode.BUYABLE,
                priceMinorUnits = 1000L,
                availableQuantity = 3,
                distanceKm = 1.0,
                verified = true,
                stale = false,
                lastConfirmedAt = null,
                rankingScore = 90.0,
                rankingReasons = listOf(SearchRankingReason.EXACT_TITLE),
                sponsored = false,
                canonicalPath = "/p/products/o1",
            ),
        )

        val ordered = SearchScorer.separateSponsored(items, pageSize = 10)
        assertThat(ordered.count { it.sponsored }).isEqualTo(2)
        assertThat(ordered.first().sponsored).isTrue()
        assertThat(ordered.last().id).isEqualTo("organic:1")
    }
}
