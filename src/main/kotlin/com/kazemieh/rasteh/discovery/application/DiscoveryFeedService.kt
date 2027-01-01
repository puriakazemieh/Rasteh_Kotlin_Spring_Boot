package com.kazemieh.rasteh.discovery.application

import com.kazemieh.rasteh.discovery.domain.SavedSearchPolicy
import com.kazemieh.rasteh.discovery.persistence.SavedSearchEntity
import com.kazemieh.rasteh.discovery.persistence.SavedSearchRepository
import com.kazemieh.rasteh.platform.application.PlatformService
import com.kazemieh.rasteh.platform.domain.NotificationChannel
import com.kazemieh.rasteh.search.domain.PersianTextNormalizer
import com.kazemieh.rasteh.search.domain.SearchEntityType
import com.kazemieh.rasteh.search.domain.SearchRequest
import com.kazemieh.rasteh.search.persistence.SearchQueryRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

data class LocalFeedItem(
    val offerId: String,
    val productId: String,
    val title: String,
    val shopLocationId: String,
    val shopName: String,
    val saleMode: String,
    val priceMinorUnits: Long?,
    val currency: String = "IRR",
    val availableQuantity: Int,
    val distanceMeters: Int? = null,
)

@Service
class DiscoveryFeedService(
    private val savedSearchRepository: SavedSearchRepository,
    private val searchQueryRepository: SearchQueryRepository,
    private val platformService: PlatformService,
    private val clock: Clock = Clock.systemUTC(),
    private val users: com.kazemieh.rasteh.identity.persistence.UserRepository? = null,
) {
    @Transactional
    fun saveSearch(
        userId: Long,
        queryRaw: String,
        cityId: Long?,
        clusterId: UUID?,
        maxPriceMinorUnits: Long?,
        notifyEnabled: Boolean = true,
        minPriceMinorUnits: Long? = null,
        categoryId: Long? = null,
        sort: String? = null,
        freshOnly: Boolean = false,
        filterVersion: Int = 0,
        condition: String? = null,
        neighborhoodIds: List<UUID> = emptyList(),
    ): SavedSearchEntity {
        val cleaned = queryRaw.trim()
        require(cleaned.isNotEmpty()) { "query must not be blank" }
        require(maxPriceMinorUnits == null || maxPriceMinorUnits >= 0L) { "maxPriceMinorUnits must not be negative" }
        require(minPriceMinorUnits == null || (minPriceMinorUnits >= 0 && (maxPriceMinorUnits == null || minPriceMinorUnits <= maxPriceMinorUnits))) { "Invalid minimum price" }
        require(filterVersion in 0..1 && sort in setOf(null, "newest", "cheapest", "expensive")) { "Invalid saved filters" }
        require(condition in setOf(null, "NEW", "USED", "REFURBISHED") && neighborhoodIds.size <= 20) { "Invalid saved selection" }
        users?.lockAccount(userId)
        require(savedSearchRepository.countByUserId(userId) < SavedSearchPolicy.MAX_SAVED_SEARCHES_PER_USER) {
            "Maximum saved searches limit (${SavedSearchPolicy.MAX_SAVED_SEARCHES_PER_USER}) reached"
        }
        return savedSearchRepository.save(
            SavedSearchEntity(
                userId = userId,
                queryRaw = cleaned.take(200),
                queryNormalized = PersianTextNormalizer.normalize(cleaned).take(200),
                cityId = cityId,
                clusterId = clusterId,
                maxPriceMinorUnits = maxPriceMinorUnits,
                notifyEnabled = notifyEnabled,
                minPriceMinorUnits = minPriceMinorUnits,
                categoryId = categoryId,
                sort = sort,
                freshOnly = freshOnly,
                filterVersion = filterVersion,
                condition = condition,
                neighborhoodIds = neighborhoodIds.distinct(),
            ),
        )
    }

    fun listSavedSearches(userId: Long): List<SavedSearchEntity> =
        savedSearchRepository.findAllByUserIdOrderByCreatedAtDesc(userId)

    @Transactional
    fun deleteSavedSearch(userId: Long, savedSearchId: UUID) {
        val entity = savedSearchRepository.findById(savedSearchId)
            .orElseThrow { NoSuchElementException("Saved search not found") }
        if (entity.userId != userId) throw SecurityException("Not authorized to delete this saved search")
        savedSearchRepository.delete(entity)
    }

    fun getLocalFeed(cityId: Long?, clusterId: UUID?, page: Int = 0, size: Int = 20): List<LocalFeedItem> {
        val safePage = page.coerceAtLeast(0)
        val safeSize = size.coerceIn(1, 50)
        val candidates = searchQueryRepository.findProductCandidates(
            request = SearchRequest(
                query = null,
                entityType = SearchEntityType.PRODUCT,
                cityId = cityId,
                clusterId = clusterId?.toString(),
                freshOnly = true,
                page = safePage,
                size = safeSize,
            ),
            expandedQuery = "",
            limit = (safePage + 1) * safeSize,
        )
        val from = (safePage * safeSize).coerceAtMost(candidates.size)
        val to = (from + safeSize).coerceAtMost(candidates.size)
        return candidates.subList(from, to).map { row ->
            LocalFeedItem(
                offerId = "offer:${row.offerId}",
                productId = "product:${row.productId}",
                title = row.title,
                shopLocationId = "shop-location:${row.shopLocationId}",
                shopName = row.shopName,
                saleMode = row.saleMode.name,
                priceMinorUnits = row.priceMinorUnits,
                currency = row.currency,
                availableQuantity = (row.onHand - row.reserved).coerceAtLeast(0),
            )
        }
    }

    @Transactional
    fun notifyMatchingSavedSearches(
        offerId: UUID,
        offerTitle: String,
        priceMinorUnits: Long?,
        stale: Boolean,
    ): Int {
        if (stale) return 0
        val now = OffsetDateTime.now(clock)
        val day = now.withOffsetSameInstant(ZoneOffset.UTC).toLocalDate()
        var notified = 0

        savedSearchRepository.findAllByNotifyEnabledTrue().forEach { saved ->
            if (SavedSearchPolicy.matchesOffer(saved.queryNormalized, saved.maxPriceMinorUnits, offerTitle, priceMinorUnits, stale)) {
                val dedupeKey = SavedSearchPolicy.dailyDigestDedupeKey(saved.userId, saved.id, day)
                val enqueued = platformService.enqueueNotification(
                    dedupeKey = dedupeKey,
                    recipientUserId = saved.userId,
                    channel = NotificationChannel.IN_APP,
                    templateKey = "SAVED_SEARCH_MATCH",
                    mandatory = false,
                    userPreferenceEnabled = true,
                    payloadJson = """{"offerId":"$offerId","savedSearchId":"${saved.id}"}""",
                )
                if (enqueued != null) {
                    saved.lastNotifiedAt = now
                    savedSearchRepository.save(saved)
                    notified++
                }
            }
        }
        return notified
    }
}
