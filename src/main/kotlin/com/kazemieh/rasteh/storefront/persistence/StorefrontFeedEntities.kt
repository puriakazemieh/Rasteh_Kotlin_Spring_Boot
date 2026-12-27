package com.kazemieh.rasteh.storefront.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "merchant_feed_connections")
class MerchantFeedConnectionEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "feed_type", nullable = false, length = 32)
    var feedType: String = "API_PUSH",

    @Column(name = "endpoint_url", length = 1024)
    var endpointUrl: String? = null,

    @Column(name = "api_key_hash", nullable = false, length = 128)
    var apiKeyHash: String = "",

    @Column(name = "sync_interval_minutes", nullable = false)
    var syncIntervalMinutes: Int = 60,

    @Column(name = "last_sync_at")
    var lastSyncAt: OffsetDateTime? = null,

    @Column(name = "last_status", nullable = false, length = 32)
    var lastStatus: String = "NEVER_RUN",

    @Column(name = "active", nullable = false)
    var active: Boolean = true,

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "merchant_feed_sync_runs")
class MerchantFeedSyncRunEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "connection_id", nullable = false)
    var connectionId: Long = 0,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "status", nullable = false, length = 32)
    var status: String = "SUCCESS",

    @Column(name = "processed_count", nullable = false)
    var processedCount: Int = 0,

    @Column(name = "succeeded_count", nullable = false)
    var succeededCount: Int = 0,

    @Column(name = "failed_count", nullable = false)
    var failedCount: Int = 0,

    @Column(name = "row_errors_json", nullable = false, columnDefinition = "TEXT")
    var rowErrorsJson: String = "[]",

    @Column(name = "started_at", nullable = false)
    var startedAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "finished_at", nullable = false)
    var finishedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "shop_stories_profiles")
class ShopStoryProfileEntity(
    @Id
    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "tagline", nullable = false, length = 240)
    var tagline: String = "",

    @Column(name = "story_markdown", nullable = false, columnDefinition = "TEXT")
    var storyMarkdown: String = "",

    @Column(name = "qr_public_path", nullable = false, length = 255)
    var qrPublicPath: String = "",

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "shop_portfolios")
class ShopPortfolioEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "title", nullable = false, length = 180)
    var title: String = "",

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    var description: String = "",

    @Column(name = "media_intent_id")
    var mediaIntentId: Long? = null,

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "shop_collections")
class ShopCollectionEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "title", nullable = false, length = 180)
    var title: String = "",

    @Column(name = "offer_ids_json", nullable = false, columnDefinition = "TEXT")
    var offerIdsJson: String = "[]",

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

interface MerchantFeedConnectionRepository : JpaRepository<MerchantFeedConnectionEntity, Long> {
    fun findAllByShopLocationIdAndActiveTrue(shopLocationId: Long): List<MerchantFeedConnectionEntity>
}

interface MerchantFeedSyncRunRepository : JpaRepository<MerchantFeedSyncRunEntity, Long> {
    fun findTop20ByShopLocationIdOrderByStartedAtDesc(shopLocationId: Long): List<MerchantFeedSyncRunEntity>
}

interface ShopStoryProfileRepository : JpaRepository<ShopStoryProfileEntity, Long>

interface ShopPortfolioRepository : JpaRepository<ShopPortfolioEntity, Long> {
    fun findAllByShopLocationIdOrderByCreatedAtDesc(shopLocationId: Long): List<ShopPortfolioEntity>
}

interface ShopCollectionRepository : JpaRepository<ShopCollectionEntity, Long> {
    fun findAllByShopLocationIdOrderByIdAsc(shopLocationId: Long): List<ShopCollectionEntity>
}
