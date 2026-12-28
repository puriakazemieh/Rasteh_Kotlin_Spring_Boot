package com.kazemieh.rasteh.storefront.api

import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.shared.security.ShopOwnershipGuard
import com.kazemieh.rasteh.shared.security.UserPrincipal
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
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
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
    private val ownershipGuard: ShopOwnershipGuard,
) {
    @PostMapping("/feed-connections")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun createFeedConnection(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: CreateFeedConnectionRequest,
    ): FeedConnectionCreatedResponse {
        ownershipGuard.assertCanManageShop(principal, shopLocationId, Capability.SHOP_CATALOG_WRITE)
        return service.createFeedConnection(shopLocationId, req.feedType, req.endpointUrl, req.syncIntervalMinutes)
    }

    @PostMapping("/feed-push")
    fun pushFeedBatch(
        @PathVariable shopLocationId: Long,
        @RequestHeader("X-Shop-Api-Key") rawApiKey: String,
        @RequestBody req: FeedPushBatchRequest,
    ): FeedPushReport =
        service.processApiPushBatch(shopLocationId, rawApiKey, req.rows)

    @GetMapping("/feed-runs")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun listSyncRuns(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
    ): List<MerchantFeedSyncRunEntity> {
        ownershipGuard.assertCanManageShop(principal, shopLocationId, Capability.SHOP_VIEW_INTERNAL)
        return service.listSyncRuns(shopLocationId)
    }

    @PutMapping("/storefront/story")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun upsertStory(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: UpsertShopStoryRequest,
    ): ShopStoryProfileEntity {
        ownershipGuard.assertCanManageShop(principal, shopLocationId, Capability.SHOP_CATALOG_WRITE)
        return service.upsertShopStory(shopLocationId, req.tagline, req.storyMarkdown)
    }

    @PostMapping("/storefront/portfolios")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun addPortfolio(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: CreatePortfolioRequest,
    ): ShopPortfolioEntity {
        ownershipGuard.assertCanManageShop(principal, shopLocationId, Capability.SHOP_CATALOG_WRITE)
        return service.addPortfolio(shopLocationId, req.title, req.description, req.mediaIntentId)
    }

    @PostMapping("/storefront/collections")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun createCollection(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: CreateCollectionRequest,
    ): ShopCollectionEntity {
        ownershipGuard.assertCanManageShop(principal, shopLocationId, Capability.SHOP_CATALOG_WRITE)
        return service.createCollection(shopLocationId, req.title, req.offerIds)
    }

    @GetMapping("/storefront")
    fun getPublicStorefront(@PathVariable shopLocationId: Long): PublicStorefrontResponse =
        service.getPublicStorefront(shopLocationId)
}
