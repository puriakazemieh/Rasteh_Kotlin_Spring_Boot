package com.kazemieh.rasteh.storefront.api

import com.kazemieh.rasteh.storefront.application.FeedConnectionCreatedResponse
import com.kazemieh.rasteh.storefront.application.FeedPushReport
import com.kazemieh.rasteh.storefront.application.PublicStorefrontResponse
import com.kazemieh.rasteh.storefront.application.StorefrontFeedService
import com.kazemieh.rasteh.storefront.domain.FeedPushRow
import com.kazemieh.rasteh.storefront.domain.MerchantFeedType
import com.kazemieh.rasteh.storefront.persistence.MerchantFeedSyncRunEntity
import com.kazemieh.rasteh.storefront.persistence.ShopCollectionEntity
import com.kazemieh.rasteh.storefront.persistence.ShopPortfolioEntity
import com.kazemieh.rasteh.storefront.persistence.ShopStoryProfileEntity
import org.springframework.web.bind.annotation.*

data class CreateFeedConnectionRequest(
    val feedType: MerchantFeedType,
    val endpointUrl: String? = null,
    val syncIntervalMinutes: Int = 60,
)

data class FeedPushBatchRequest(
    val rows: List<FeedPushRow>,
)

data class UpsertShopStoryRequest(
    val tagline: String = "",
    val storyMarkdown: String = "",
)

data class CreatePortfolioRequest(
    val title: String,
    val description: String = "",
    val mediaIntentId: Long? = null,
)

data class CreateCollectionRequest(
    val title: String,
    val offerIds: List<Long> = emptyList(),
)

@RestController
@RequestMapping("/api/v1/shops/{shopLocationId}")
class StorefrontFeedController(
    private val service: StorefrontFeedService,
) {
    @PostMapping("/feed-connections")
    fun createFeedConnection(
        @PathVariable shopLocationId: Long,
        @RequestBody req: CreateFeedConnectionRequest,
    ): FeedConnectionCreatedResponse =
        service.createFeedConnection(shopLocationId, req.feedType, req.endpointUrl, req.syncIntervalMinutes)

    @PostMapping("/feed-push")
    fun pushFeedBatch(
        @PathVariable shopLocationId: Long,
        @RequestHeader("X-Shop-Api-Key") rawApiKey: String,
        @RequestBody req: FeedPushBatchRequest,
    ): FeedPushReport =
        service.processApiPushBatch(shopLocationId, rawApiKey, req.rows)

    @GetMapping("/feed-runs")
    fun listSyncRuns(@PathVariable shopLocationId: Long): List<MerchantFeedSyncRunEntity> =
        service.listSyncRuns(shopLocationId)

    @PutMapping("/storefront/story")
    fun upsertStory(
        @PathVariable shopLocationId: Long,
        @RequestBody req: UpsertShopStoryRequest,
    ): ShopStoryProfileEntity =
        service.upsertShopStory(shopLocationId, req.tagline, req.storyMarkdown)

    @PostMapping("/storefront/portfolios")
    fun addPortfolio(
        @PathVariable shopLocationId: Long,
        @RequestBody req: CreatePortfolioRequest,
    ): ShopPortfolioEntity =
        service.addPortfolio(shopLocationId, req.title, req.description, req.mediaIntentId)

    @PostMapping("/storefront/collections")
    fun createCollection(
        @PathVariable shopLocationId: Long,
        @RequestBody req: CreateCollectionRequest,
    ): ShopCollectionEntity =
        service.createCollection(shopLocationId, req.title, req.offerIds)

    @GetMapping("/storefront")
    fun getPublicStorefront(@PathVariable shopLocationId: Long): PublicStorefrontResponse =
        service.getPublicStorefront(shopLocationId)
}
