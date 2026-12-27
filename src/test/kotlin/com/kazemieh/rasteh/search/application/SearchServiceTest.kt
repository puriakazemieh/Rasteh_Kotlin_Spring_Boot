package com.kazemieh.rasteh.search.application

import com.kazemieh.rasteh.canonical.domain.SaleMode
import com.kazemieh.rasteh.search.domain.SearchEntityType
import com.kazemieh.rasteh.search.domain.SearchRankingReason
import com.kazemieh.rasteh.search.domain.SearchRequest
import com.kazemieh.rasteh.search.persistence.ProductSearchRow
import com.kazemieh.rasteh.search.persistence.SearchBrandAliasEntity
import com.kazemieh.rasteh.search.persistence.SearchBrandAliasRepository
import com.kazemieh.rasteh.search.persistence.SearchEventEntity
import com.kazemieh.rasteh.search.persistence.SearchEventRepository
import com.kazemieh.rasteh.search.persistence.SearchQueryRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class SearchServiceTest {
    private val searchQueryRepository = mockk<SearchQueryRepository>()
    private val brandAliasRepository = mockk<SearchBrandAliasRepository>()
    private val searchEventRepository = mockk<SearchEventRepository>()

    private val service = SearchService(
        searchQueryRepository = searchQueryRepository,
        brandAliasRepository = brandAliasRepository,
        searchEventRepository = searchEventRepository,
    )

    @Test
    fun `normalizes persian query returns ranking reasons and logs search event`() {
        val productId = UUID.randomUUID()
        val shopId = UUID.randomUUID()
        val offerId = UUID.randomUUID()

        every { brandAliasRepository.findAllByActiveTrue() } returns emptyList()
        every { searchQueryRepository.findProductCandidates(any(), "کابل برق", any()) } returns listOf(
            ProductSearchRow(
                offerId = offerId,
                productId = productId,
                title = "کابل برق مسی",
                normalizedTitle = "کابل برق مسی",
                shopLocationId = shopId,
                shopName = "الکتریکی لاله‌زار",
                saleMode = SaleMode.BUYABLE,
                priceMinorUnits = 250_000L,
                currency = "IRR",
                onHand = 10,
                reserved = 2,
                stale = false,
                lastConfirmedAt = null,
                lat = 35.69,
                lng = 51.42,
            ),
        )
        every { searchEventRepository.save(any<SearchEventEntity>()) } answers { firstArg() }

        val response = service.search(
            SearchRequest(
                query = "كابلِ برق",
                entityType = SearchEntityType.PRODUCT,
                cityId = 1L,
                lat = 35.691,
                lng = 51.421,
            ),
        )

        assertThat(response.totalElements).isEqualTo(1)
        assertThat(response.zeroResult).isFalse()
        assertThat(response.queryNormalized).isEqualTo("کابل برق")
        assertThat(response.items.first().availableQuantity).isEqualTo(8)
        assertThat(response.items.first().rankingReasons).contains(
            SearchRankingReason.TITLE_MATCH,
            SearchRankingReason.NEARBY,
            SearchRankingReason.FRESH_INVENTORY,
            SearchRankingReason.BUYABLE_AVAILABLE,
        )
        verify { searchEventRepository.save(match { !it.zeroResult && it.resultCount == 1 && it.cityId == 1L }) }
    }

    @Test
    fun `expands brand alias before querying database`() {
        every { brandAliasRepository.findAllByActiveTrue() } returns listOf(
            SearchBrandAliasEntity(aliasNormalized = "led", canonicalTerm = "ال ای دی", active = true),
        )
        every { searchQueryRepository.findProductCandidates(any(), "ال ای دی", any()) } returns emptyList()
        every { searchEventRepository.save(any<SearchEventEntity>()) } answers { firstArg() }

        val response = service.search(SearchRequest(query = "LED", entityType = SearchEntityType.PRODUCT))

        assertThat(response.zeroResult).isTrue()
        verify { searchQueryRepository.findProductCandidates(any(), "ال ای دی", any()) }
    }

    @Test
    fun `returns zero result suggestions when no matches found`() {
        every { brandAliasRepository.findAllByActiveTrue() } returns emptyList()
        every { searchQueryRepository.findProductCandidates(any(), any(), any()) } returns emptyList()
        every { searchQueryRepository.findShopCandidates(any(), any(), any()) } returns emptyList()
        every { searchEventRepository.save(any<SearchEventEntity>()) } answers { firstArg() }

        val response = service.search(SearchRequest(query = "محصول ناموجود", entityType = SearchEntityType.ALL))

        assertThat(response.zeroResult).isTrue()
        assertThat(response.items).isEmpty()
        assertThat(response.suggestions).isNotEmpty()
        verify { searchEventRepository.save(match { it.zeroResult && it.intent == "ZERO_RESULT" }) }
    }
}
