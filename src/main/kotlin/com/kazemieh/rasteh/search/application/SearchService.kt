package com.kazemieh.rasteh.search.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalProductRepository
import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.search.domain.PersianTextNormalizer
import com.kazemieh.rasteh.search.domain.SearchEntityType
import com.kazemieh.rasteh.search.domain.SearchRequest
import com.kazemieh.rasteh.search.domain.SearchResponse
import com.kazemieh.rasteh.search.domain.SearchResultItem
import com.kazemieh.rasteh.search.domain.SearchScoreInput
import com.kazemieh.rasteh.search.domain.SearchScorer
import com.kazemieh.rasteh.search.persistence.SearchBrandAliasRepository
import com.kazemieh.rasteh.search.persistence.SearchEventEntity
import com.kazemieh.rasteh.search.persistence.SearchEventRepository
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class SearchService(
    private val shopOfferRepository: ShopOfferRepository,
    private val productRepository: CanonicalProductRepository,
    private val shopLocationRepository: CanonicalShopLocationRepository,
    private val brandAliasRepository: SearchBrandAliasRepository,
    private val searchEventRepository: SearchEventRepository,
) {
    fun search(request: SearchRequest): SearchResponse {
        val rawNormalized = PersianTextNormalizer.normalize(request.query)
        val expandedQuery = expandAliases(rawNormalized)

        val scored = mutableListOf<SearchResultItem>()
        if (request.entityType == SearchEntityType.ALL || request.entityType == SearchEntityType.PRODUCT) {
            scored.addAll(searchProducts(request, expandedQuery))
        }
        if (request.entityType == SearchEntityType.ALL || request.entityType == SearchEntityType.SHOP) {
            scored.addAll(searchShops(request, expandedQuery))
        }

        val ordered = SearchScorer.separateSponsored(scored, request.size)
        val total = ordered.size.toLong()
        val totalPages = if (total == 0L) 0 else ((total + request.size - 1) / request.size).toInt()
        val fromIndex = (request.page * request.size).coerceAtMost(ordered.size)
        val toIndex = (fromIndex + request.size).coerceAtMost(ordered.size)
        val pageItems = ordered.subList(fromIndex, toIndex)
        val zeroResult = total == 0L

        recordSearchEvent(
            queryNormalized = rawNormalized.take(200),
            entityType = request.entityType,
            resultCount = total.toInt(),
            zeroResult = zeroResult,
            cityId = request.cityId,
            clusterId = request.clusterId?.let { runCatching { UUID.fromString(it) }.getOrNull() },
        )

        val suggestions = if (zeroResult && rawNormalized.isNotBlank()) {
            listOf("فیلترها را ساده‌تر کنید", "املای عبارت را بررسی کنید", "جستجو را در کل شهر گسترش دهید")
        } else {
            emptyList()
        }

        return SearchResponse(
            items = pageItems,
            page = request.page,
            size = request.size,
            totalElements = total,
            totalPages = totalPages,
            queryNormalized = rawNormalized,
            zeroResult = zeroResult,
            suggestions = suggestions,
            sponsoredCount = pageItems.count { it.sponsored },
        )
    }

    fun recordClick(query: String?, entityId: String, intent: String = "CLICK") {
        val safeIntent = intent.uppercase().take(32).ifBlank { "CLICK" }
        val normalizedQuery = PersianTextNormalizer.normalize(query).take(200)
        runCatching {
            searchEventRepository.save(
                SearchEventEntity(
                    queryNormalized = normalizedQuery,
                    entityType = SearchEntityType.ALL.name,
                    resultCount = 0,
                    zeroResult = false,
                    clickedEntityId = entityId.take(120),
                    intent = safeIntent,
                ),
            )
        }
    }

    private fun expandAliases(normalizedQuery: String): String {
        if (normalizedQuery.isBlank()) return ""
        val aliases = runCatching {
            brandAliasRepository.findAllByActiveTrue().associate { it.aliasNormalized to it.canonicalTerm }
        }.getOrDefault(emptyMap())
        if (aliases.isEmpty()) return normalizedQuery
        return aliases[normalizedQuery] ?: normalizedQuery
    }

    private fun searchProducts(request: SearchRequest, normalizedQuery: String): List<SearchResultItem> {
        val productsById = productRepository.findAll().associateBy { it.id }
        val shopsById = shopLocationRepository.findAll().associateBy { it.id }
        val tokens = PersianTextNormalizer.tokenize(normalizedQuery)

        return shopOfferRepository.findAll().asSequence()
            .filter { it.active }
            .filter { request.mode == null || it.saleMode == request.mode }
            .filter { !request.freshOnly || !it.stale }
            .filter { offer ->
                val price = offer.priceMinorUnits
                val minOk = request.minPriceMinorUnits == null || (price != null && price >= request.minPriceMinorUnits)
                val maxOk = request.maxPriceMinorUnits == null || (price != null && price <= request.maxPriceMinorUnits)
                minOk && maxOk
            }
            .mapNotNull { offer ->
                val product = productsById[offer.productId] ?: return@mapNotNull null
                val shop = shopsById[offer.shopLocationId] ?: return@mapNotNull null
                val normalizedTitle = product.normalizedTitle ?: PersianTextNormalizer.normalize(product.title)
                if (tokens.isNotEmpty() && tokens.none { normalizedTitle.contains(it) }) return@mapNotNull null

                val distanceKm = computeDistance(request, shop.lat, shop.lng)
                if (request.radiusKm != null && (distanceKm == null || distanceKm > request.radiusKm)) {
                    return@mapNotNull null
                }

                val available = (offer.onHand - offer.reserved).coerceAtLeast(0)
                val score = SearchScorer.score(
                    SearchScoreInput(
                        normalizedQuery = normalizedQuery,
                        normalizedTitle = normalizedTitle,
                        distanceKm = distanceKm,
                        verified = true,
                        stale = offer.stale,
                        saleMode = offer.saleMode,
                        availableQuantity = available,
                        sponsored = false,
                    ),
                )

                SearchResultItem(
                    id = "offer:${offer.id}",
                    entityType = SearchEntityType.PRODUCT,
                    title = product.title,
                    shopLocationId = "shop-location:${shop.id}",
                    shopName = shop.name,
                    saleMode = offer.saleMode,
                    priceMinorUnits = offer.priceMinorUnits,
                    currency = offer.currency,
                    availableQuantity = available,
                    distanceKm = distanceKm,
                    verified = true,
                    stale = offer.stale,
                    lastConfirmedAt = offer.lastConfirmedAt,
                    rankingScore = score.score,
                    rankingReasons = score.reasons,
                    sponsored = false,
                    canonicalPath = "/p/products/${product.id}",
                )
            }
            .toList()
    }

    private fun searchShops(request: SearchRequest, normalizedQuery: String): List<SearchResultItem> {
        val tokens = PersianTextNormalizer.tokenize(normalizedQuery)
        return shopLocationRepository.findAll().asSequence()
            .mapNotNull { shop ->
                val normalizedName = shop.normalizedName ?: PersianTextNormalizer.normalize(shop.name)
                if (tokens.isNotEmpty() && tokens.none { normalizedName.contains(it) }) return@mapNotNull null

                val distanceKm = computeDistance(request, shop.lat, shop.lng)
                if (request.radiusKm != null && (distanceKm == null || distanceKm > request.radiusKm)) {
                    return@mapNotNull null
                }

                val score = SearchScorer.score(
                    SearchScoreInput(
                        normalizedQuery = normalizedQuery,
                        normalizedTitle = normalizedName,
                        distanceKm = distanceKm,
                        verified = true,
                        stale = false,
                        saleMode = null,
                        availableQuantity = 0,
                        sponsored = false,
                    ),
                )

                SearchResultItem(
                    id = "shop-location:${shop.id}",
                    entityType = SearchEntityType.SHOP,
                    title = shop.name,
                    shopLocationId = "shop-location:${shop.id}",
                    shopName = shop.name,
                    saleMode = null,
                    priceMinorUnits = null,
                    availableQuantity = 0,
                    distanceKm = distanceKm,
                    verified = true,
                    stale = false,
                    lastConfirmedAt = null,
                    rankingScore = score.score,
                    rankingReasons = score.reasons,
                    sponsored = false,
                    canonicalPath = "/p/shops/${shop.id}",
                )
            }
            .toList()
    }

    private fun computeDistance(request: SearchRequest, lat: Double?, lng: Double?): Double? {
        if (request.lat == null || request.lng == null || lat == null || lng == null) return null
        return SearchScorer.haversineKm(request.lat, request.lng, lat, lng)
    }

    private fun recordSearchEvent(
        queryNormalized: String,
        entityType: SearchEntityType,
        resultCount: Int,
        zeroResult: Boolean,
        cityId: Long?,
        clusterId: UUID?,
    ) {
        runCatching {
            searchEventRepository.save(
                SearchEventEntity(
                    queryNormalized = queryNormalized,
                    entityType = entityType.name,
                    resultCount = resultCount.coerceAtLeast(0),
                    zeroResult = zeroResult,
                    cityId = cityId,
                    clusterId = clusterId,
                    intent = if (zeroResult) "ZERO_RESULT" else "SEARCH",
                ),
            )
        }
    }
}
