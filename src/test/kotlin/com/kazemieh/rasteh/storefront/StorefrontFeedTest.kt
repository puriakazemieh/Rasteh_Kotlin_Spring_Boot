package com.kazemieh.rasteh.storefront

import com.kazemieh.rasteh.storefront.application.StorefrontFeedService
import com.kazemieh.rasteh.storefront.domain.*
import com.kazemieh.rasteh.storefront.persistence.*
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class StorefrontFeedTest {

    @Test
    fun `SSRF guard blocks http, localhost, metadata, and private IPs while allowing https public domains`() {
        val blocked = listOf(
            "http://shop.example.ir/feed.json",
            "https://localhost/feed.json",
            "https://127.0.0.1/feed.json",
            "https://169.254.169.254/latest/meta-data/",
            "https://10.0.0.5/internal",
            "https://192.168.1.10/pos",
            "https://[::1]/feed",
            "https://user:pass@shop.example.ir/feed.json",
        )
        blocked.forEach { url ->
            assertThrows(IllegalArgumentException::class.java, { SsrfUrlGuard.validate(url) }, "Should block $url")
        }

        assertDoesNotThrow {
            SsrfUrlGuard.validate("https://shop.example.ir/wp-json/wc/v3/products")
        }
    }

    @Test
    fun `API key is stored hashed only and isolated to a single shopLocationId`() {
        val connRepo = mockk<MerchantFeedConnectionRepository>()
        val runRepo = mockk<MerchantFeedSyncRunRepository>()
        val savedConnSlot = slot<MerchantFeedConnectionEntity>()

        every { connRepo.save(capture(savedConnSlot)) } answers {
            savedConnSlot.captured.apply { id = 11L }
        }
        every { runRepo.save(any()) } answers { firstArg<MerchantFeedSyncRunEntity>().apply { id = 99L } }

        val service = StorefrontFeedService(
            connectionRepository = connRepo,
            syncRunRepository = runRepo,
            storyRepository = mockk(relaxed = true),
            portfolioRepository = mockk(relaxed = true),
            collectionRepository = mockk(relaxed = true),
        )

        val created = service.createFeedConnection(
            shopLocationId = 100L,
            feedType = MerchantFeedType.API_PUSH,
            endpointUrl = null,
        )
        assertNotEquals(created.oneTimeApiKey, savedConnSlot.captured.apiKeyHash)
        assertEquals(64, savedConnSlot.captured.apiKeyHash.length)

        // Shop 100 has this connection; Shop 200 has none
        every { connRepo.findAllByShopLocationIdAndActiveTrue(100L) } returns listOf(savedConnSlot.captured)
        every { connRepo.findAllByShopLocationIdAndActiveTrue(200L) } returns emptyList()

        // Shop 100 key must NOT work for Shop 200
        assertThrows(SecurityException::class.java) {
            service.processApiPushBatch(
                shopLocationId = 200L,
                rawApiKey = created.oneTimeApiKey,
                rows = listOf(FeedPushRow("SKU-1", "کابل HDMI", 2_500_000L, 5)),
            )
        }

        // Partial failure on Shop 100: valid row succeeds, invalid row is reported
        val report = service.processApiPushBatch(
            shopLocationId = 100L,
            rawApiKey = created.oneTimeApiKey,
            rows = listOf(
                FeedPushRow("SKU-1", "کابل HDMI", 2_500_000L, 5),
                FeedPushRow("SKU-2", "کالای معیوب", -100L, 2),
            ),
        )
        assertEquals(FeedSyncStatus.PARTIAL_FAILURE, report.status)
        assertEquals(2, report.processedCount)
        assertEquals(1, report.succeededCount)
        assertEquals(1, report.failedCount)
        assertEquals("SKU-2", report.rowErrors.single().externalSku)
    }
}
