package com.kazemieh.rasteh.storefront.application

import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopProductRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopProductEntity
import com.kazemieh.rasteh.storefront.domain.*
import com.kazemieh.rasteh.storefront.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Clock
import java.time.OffsetDateTime

data class FeedConnectionCreatedResponse(
    val connectionId: Long,
    val shopLocationId: Long,
    val feedType: String,
    val endpointUrl: String?,
    val syncIntervalMinutes: Int,
    /** Returned ONCE on creation; only SHA-256 hash is persisted. */
    val oneTimeApiKey: String,
)

data class FeedPushReport(
    val runId: Long,
    val shopLocationId: Long,
    val status: FeedSyncStatus,
    val processedCount: Int,
    val succeededCount: Int,
    val failedCount: Int,
    val rowErrors: List<FeedRowError>,
    val freshnessRefreshedAt: OffsetDateTime,
)

data class PublicStorefrontResponse(
    val shopLocationId: Long,
    val tagline: String,
    val storyMarkdown: String,
    val qrPublicPath: String,
    val portfolios: List<ShopPortfolioEntity>,
    val collections: List<ShopCollectionEntity>,
)

@Service
class StorefrontFeedService(
    private val connectionRepository: MerchantFeedConnectionRepository,
    private val syncRunRepository: MerchantFeedSyncRunRepository,
    private val storyRepository: ShopStoryProfileRepository,
    private val portfolioRepository: ShopPortfolioRepository,
    private val collectionRepository: ShopCollectionRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val shopProductRepository: ShopProductRepository? = null,
    private val shopRepository: ShopRepository? = null,
    private val shopOfferRepository: ShopOfferRepository? = null,
) {
    @Transactional
    fun createFeedConnection(
        shopLocationId: Long,
        feedType: MerchantFeedType,
        endpointUrl: String?,
        syncIntervalMinutes: Int = 60,
    ): FeedConnectionCreatedResponse {
        require(syncIntervalMinutes in 5..1440) { "syncIntervalMinutes must be 5..1440" }
        val cleanUrl = endpointUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanUrl != null) {
            SsrfUrlGuard.validate(cleanUrl)
        } else if (feedType != MerchantFeedType.API_PUSH) {
            throw IllegalArgumentException("endpointUrl is required for $feedType")
        }

        val rawKey = ApiKeyHasher.generateRawKey()
        val keyHash = ApiKeyHasher.sha256Hex(rawKey)
        val now = OffsetDateTime.now(clock)
        val saved = connectionRepository.save(
            MerchantFeedConnectionEntity(
                shopLocationId = shopLocationId,
                feedType = feedType.name,
                endpointUrl = cleanUrl,
                apiKeyHash = keyHash,
                syncIntervalMinutes = syncIntervalMinutes,
                lastStatus = "NEVER_RUN",
                active = true,
                createdAt = now,
                updatedAt = now,
            ),
        )
        return FeedConnectionCreatedResponse(
            connectionId = saved.id ?: 0L,
            shopLocationId = shopLocationId,
            feedType = saved.feedType,
            endpointUrl = saved.endpointUrl,
            syncIntervalMinutes = saved.syncIntervalMinutes,
            oneTimeApiKey = rawKey,
        )
    }

    @Transactional
    fun processApiPushBatch(
        shopLocationId: Long,
        rawApiKey: String,
        rows: List<FeedPushRow>,
    ): FeedPushReport {
        val activeConnections = connectionRepository.findAllByShopLocationIdAndActiveTrue(shopLocationId)
        val matched = activeConnections.firstOrNull { ApiKeyHasher.matches(rawApiKey, it.apiKeyHash) }
            ?: throw SecurityException("Invalid or out-of-scope API key for shopLocationId=$shopLocationId")

        val startedAt = OffsetDateTime.now(clock)
        val eval = FeedRowValidator.evaluateBatch(rows)
        val finishedAt = OffsetDateTime.now(clock)

        syncValidRowsToOffers(shopLocationId, eval.validRows, finishedAt)

        val errorsJson = eval.errors.joinToString(prefix = "[", postfix = "]") { err ->
            val escapedSku = err.externalSku.replace("\"", "\\\"")
            val escapedReason = err.reason.replace("\"", "\\\"")
            """{"rowIndex":${err.rowIndex},"externalSku":"$escapedSku","reason":"$escapedReason"}"""
        }

        val run = syncRunRepository.save(
            MerchantFeedSyncRunEntity(
                connectionId = matched.id ?: 0L,
                shopLocationId = shopLocationId,
                status = eval.status.name,
                processedCount = rows.size,
                succeededCount = eval.validRows.size,
                failedCount = eval.errors.size,
                rowErrorsJson = errorsJson,
                startedAt = startedAt,
                finishedAt = finishedAt,
            ),
        )

        matched.lastSyncAt = finishedAt
        matched.lastStatus = eval.status.name
        matched.updatedAt = finishedAt
        connectionRepository.save(matched)

        return FeedPushReport(
            runId = run.id ?: 0L,
            shopLocationId = shopLocationId,
            status = eval.status,
            processedCount = rows.size,
            succeededCount = eval.validRows.size,
            failedCount = eval.errors.size,
            rowErrors = eval.errors,
            freshnessRefreshedAt = finishedAt,
        )
    }

    @Transactional(readOnly = true)
    fun listSyncRuns(shopLocationId: Long): List<MerchantFeedSyncRunEntity> =
        syncRunRepository.findTop20ByShopLocationIdOrderByStartedAtDesc(shopLocationId)

    @Transactional
    fun upsertShopStory(
        shopLocationId: Long,
        tagline: String,
        storyMarkdown: String,
    ): ShopStoryProfileEntity {
        val existing = storyRepository.findById(shopLocationId).orElse(null)
            ?: ShopStoryProfileEntity(
                shopLocationId = shopLocationId,
                qrPublicPath = "/p/shops/$shopLocationId",
            )
        existing.tagline = tagline.trim().take(240)
        existing.storyMarkdown = storyMarkdown.trim()
        existing.qrPublicPath = "/p/shops/$shopLocationId"
        existing.updatedAt = OffsetDateTime.now(clock)
        return storyRepository.save(existing)
    }

    @Transactional
    fun addPortfolio(
        shopLocationId: Long,
        title: String,
        description: String,
        mediaIntentId: Long?,
    ): ShopPortfolioEntity {
        require(title.isNotBlank()) { "Portfolio title is required" }
        return portfolioRepository.save(
            ShopPortfolioEntity(
                shopLocationId = shopLocationId,
                title = title.trim().take(180),
                description = description.trim(),
                mediaIntentId = mediaIntentId,
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional
    fun createCollection(
        shopLocationId: Long,
        title: String,
        offerIds: List<Long>,
    ): ShopCollectionEntity {
        require(title.isNotBlank()) { "Collection title is required" }
        val now = OffsetDateTime.now(clock)
        return collectionRepository.save(
            ShopCollectionEntity(
                shopLocationId = shopLocationId,
                title = title.trim().take(180),
                offerIdsJson = offerIds.distinct().joinToString(prefix = "[", postfix = "]"),
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    @Transactional(readOnly = true)
    fun getPublicStorefront(shopLocationId: Long): PublicStorefrontResponse {
        val story = storyRepository.findById(shopLocationId).orElse(null)
        return PublicStorefrontResponse(
            shopLocationId = shopLocationId,
            tagline = story?.tagline ?: "",
            storyMarkdown = story?.storyMarkdown ?: "",
            qrPublicPath = story?.qrPublicPath ?: "/p/shops/$shopLocationId",
            portfolios = portfolioRepository.findAllByShopLocationIdOrderByCreatedAtDesc(shopLocationId),
            collections = collectionRepository.findAllByShopLocationIdOrderByIdAsc(shopLocationId),
        )
    }

    /**
     * Synchronizes valid pushed feed rows into `shop_products` (legacy offers table) when wired.
     * Matches existing items by case-insensitive product title inside the same shop.
     */
    private fun syncValidRowsToOffers(shopLocationId: Long, validRows: List<FeedPushRow>, syncedAt: OffsetDateTime) {
        if (validRows.isEmpty()) return
        val productRepo = shopProductRepository ?: return
        val shopRepo = shopRepository ?: return
        val shop = shopRepo.findById(shopLocationId).orElse(null) ?: return
        val existingByName = productRepo.findAllByShopIdOrderByIdDesc(shopLocationId)
            .associateBy { it.name.trim().lowercase() }
            .toMutableMap()

        for (row in validRows) {
            val normalizedName = row.title.trim().lowercase()
            val target = existingByName[normalizedName] ?: ShopProductEntity(
                shop = shop,
                name = row.title.trim().take(180),
            )
            target.price = BigDecimal.valueOf(row.priceMinorUnits)
            target.stock = row.stockCount
            target.active = row.stockCount > 0
            val saved = productRepo.save(target)
            existingByName[normalizedName] = saved

            // Also renew canonical ShopOfferEntity freshness when linked via external_shop_product_id
            val canonicalRepo = shopOfferRepository ?: continue
            canonicalRepo.findByExternalShopProductId(saved.id)?.let { offer ->
                offer.priceMinorUnits = row.priceMinorUnits
                offer.onHand = row.stockCount
                offer.active = row.stockCount > 0
                offer.stale = false
                offer.lastConfirmedAt = syncedAt
                canonicalRepo.save(offer)
            }
        }
    }
}
