package com.kazemieh.rasteh.search.application

import com.kazemieh.rasteh.canonical.domain.SaleMode
import com.kazemieh.rasteh.canonical.persistence.CanonicalProductRepository
import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.canonical.persistence.entity.CanonicalProductEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopLocationEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopOfferEntity
import com.kazemieh.rasteh.search.domain.SearchEntityType
import com.kazemieh.rasteh.search.domain.SearchRankingReason
import com.kazemieh.rasteh.search.domain.SearchRequest
import com.kazemieh.rasteh.search.persistence.SearchBrandAliasRepository
import com.kazemieh.rasteh.search.persistence.SearchEventEntity
import com.kazemieh.rasteh.search.persistence.SearchEventRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class SearchServiceTest {
    private val shopOfferRepository = mockk<ShopOfferRepository>()
    private val productRepository = mockk<CanonicalProductRepository>()
    private val shopLocationRepository = mockk<CanonicalShopLocationRepository>()
    private val brandAliasRepository = mockk<SearchBrandAliasRepository>()
    private val searchEventRepository = mockk<SearchEventRepository>()

    private val service = SearchService(
        shopOfferRepository = shopOfferRepository,
        productRepository = productRepository,
        shopLocationRepository = shopLocationRepository,
        brandAliasRepository = brandAliasRepository,
        searchEventRepository = searchEventRepository,
    )

    @Test
    fun `normalizes persian query returns ranking reasons and logs search event`() {
        val productId = UUID.randomUUID()
        val shopId = UUID.randomUUID()
        val offerId = UUID.randomUUID()

        every { brandAliasRepository.findAllByActiveTrue() } returns emptyList()
        every { productRepository.findAll() } returns listOf(
            CanonicalProductEntity(id = productId, title = "کابل برق مسی", normalizedTitle = "کابل برق مسی"),
        )
        every { shopLocationRepository.findAll() } returns listOf(
            ShopLocationEntity(id = shopId, name = "الکتریکی لاله‌زار", normalizedName = "الکتریکی لاله زار", lat = 35.69, lng = 51.42),
        )
        every { shopOfferRepository.findAll() } returns listOf(
            ShopOfferEntity(
                id = offerId,
                shopLocationId = shopId,
                productId = productId,
                priceMinorUnits = 250_000L,
                saleMode = SaleMode.BUYABLE,
                onHand = 10,
                reserved = 2,
                active = true,
                stale = false,
            ),
        )
        every { searchEventRepository.save(any<SearchEventEntity>()) } answers { firstArg() }

        val response = service.search(
            SearchRequest(
                query = "كابلِ برق",
                entityType = SearchEntityType.PRODUCT,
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
        verify { searchEventRepository.save(match { !it.zeroResult && it.resultCount == 1 }) }
    }

    @Test
    fun `returns zero result suggestions when no matches found`() {
        every { brandAliasRepository.findAllByActiveTrue() } returns emptyList()
        every { productRepository.findAll() } returns emptyList()
        every { shopLocationRepository.findAll() } returns emptyList()
        every { shopOfferRepository.findAll() } returns emptyList()
        every { searchEventRepository.save(any<SearchEventEntity>()) } answers { firstArg() }

        val response = service.search(SearchRequest(query = "محصول ناموجود", entityType = SearchEntityType.ALL))

        assertThat(response.zeroResult).isTrue()
        assertThat(response.items).isEmpty()
        assertThat(response.suggestions).isNotEmpty()
        verify { searchEventRepository.save(match { it.zeroResult && it.intent == "ZERO_RESULT" }) }
    }
}
