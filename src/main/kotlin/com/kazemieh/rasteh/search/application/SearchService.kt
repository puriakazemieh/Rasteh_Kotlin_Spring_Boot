package com.kazemieh.rasteh.search.application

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
import com.kazemieh.rasteh.search.persistence.SearchQueryRepository
import org.springframework.stereotype.Service
import java.util.UUID

@Service("canonicalSearchService")
class SearchService(
    private val searchQueryRepository: SearchQueryRepository,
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
        return searchQueryRepository.findProductCandidates(request, normalizedQuery)
            .mapNotNull { row ->
                val distanceKm = computeDistance(request, row.lat, row.lng)
                if (request.radiusKm != null && (distanceKm == null || distanceKm > request.radiusKm)) {
                    return@mapNotNull null
                }

                val available = (row.onHand - row.reserved).coerceAtLeast(0)
                val score = SearchScorer.score(
                    SearchScoreInput(
                        normalizedQuery = normalizedQuery,
                        normalizedTitle = row.normalizedTitle,
                        distanceKm = distanceKm,
                        verified = true,
                        stale = row.stale,
                        saleMode = row.saleMode,
                        availableQuantity = available,
                        sponsored = false,
                    ),
                )

                SearchResultItem(
                    id = "offer:${row.offerId}",
                    entityType = SearchEntityType.PRODUCT,
                    title = row.title,
                    shopLocationId = "shop-location:${row.shopLocationId}",
                    shopName = row.shopName,
                    saleMode = row.saleMode,
                    priceMinorUnits = row.priceMinorUnits,
                    currency = row.currency,
                    availableQuantity = available,
                    distanceKm = distanceKm,
                    verified = true,
                    stale = row.stale,
                    lastConfirmedAt = row.lastConfirmedAt,
                    rankingScore = score.score,
                    rankingReasons = score.reasons,
                    sponsored = false,
                    canonicalPath = "/p/products/${row.productId}",
                )
            }
    }

    private fun searchShops(request: SearchRequest, normalizedQuery: String): List<SearchResultItem> {
        return searchQueryRepository.findShopCandidates(request, normalizedQuery)
            .mapNotNull { row ->
                val distanceKm = computeDistance(request, row.lat, row.lng)
                if (request.radiusKm != null && (distanceKm == null || distanceKm > request.radiusKm)) {
                    return@mapNotNull null
                }

                val score = SearchScorer.score(
                    SearchScoreInput(
                        normalizedQuery = normalizedQuery,
                        normalizedTitle = row.normalizedName,
                        distanceKm = distanceKm,
                        verified = true,
                        stale = false,
                        saleMode = null,
                        availableQuantity = 0,
                        sponsored = false,
                    ),
                )

                SearchResultItem(
                    id = "shop-location:${row.shopLocationId}",
                    entityType = SearchEntityType.SHOP,
                    title = row.name,
                    shopLocationId = "shop-location:${row.shopLocationId}",
                    shopName = row.name,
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
                    canonicalPath = "/p/shops/${row.shopLocationId}",
                    legacyShopId = row.legacyShopId,
                )
            }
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
