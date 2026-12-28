package com.kazemieh.rasteh.integration

import com.kazemieh.rasteh.chattools.persistence.ChatOfferCardEntity
import com.kazemieh.rasteh.chattools.persistence.ChatOfferCardRepository
import com.kazemieh.rasteh.ecosystem.persistence.LocalFlashDealEntity
import com.kazemieh.rasteh.ecosystem.persistence.LocalFlashDealRepository
import com.kazemieh.rasteh.ecosystem.persistence.SponsoredPlacementEntity
import com.kazemieh.rasteh.ecosystem.persistence.SponsoredPlacementRepository
import com.kazemieh.rasteh.logistics.application.LocalLogisticsService
import com.kazemieh.rasteh.logistics.domain.PodCodeVerifier
import com.kazemieh.rasteh.logistics.domain.ShipmentStatus
import com.kazemieh.rasteh.logistics.persistence.FulfillmentShipmentEntity
import com.kazemieh.rasteh.logistics.persistence.FulfillmentShipmentRepository
import com.kazemieh.rasteh.marketplace.application.SearchService
import com.kazemieh.rasteh.marketplace.domain.OrderStatus
import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.order.MarketplaceOrderRepository
import com.kazemieh.rasteh.marketplace.order.entity.MarketplaceOrderEntity
import com.kazemieh.rasteh.marketplace.persistence.ShopProductRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopProductEntity
import com.kazemieh.rasteh.platform.application.PlatformService
import com.kazemieh.rasteh.platform.domain.ModerationQueueType
import com.kazemieh.rasteh.platform.domain.ModerationSeverity
import com.kazemieh.rasteh.safety.application.ChatSafetyService
import com.kazemieh.rasteh.safety.domain.FailClosedEscrowPartnerAdapter
import com.kazemieh.rasteh.safety.persistence.ChatSafetyFlagRepository
import com.kazemieh.rasteh.scorecard.application.SellerScorecardService
import com.kazemieh.rasteh.scorecard.domain.GuaranteeReferenceType
import com.kazemieh.rasteh.scorecard.persistence.GuaranteeClaimEntity
import com.kazemieh.rasteh.scorecard.persistence.GuaranteeClaimRepository
import com.kazemieh.rasteh.scorecard.persistence.SellerHealthSnapshotEntity
import com.kazemieh.rasteh.scorecard.persistence.SellerHealthSnapshotRepository
import com.kazemieh.rasteh.shared.scheduling.BenchmarkLifecycleScheduler
import com.kazemieh.rasteh.storefront.application.StorefrontFeedService
import com.kazemieh.rasteh.storefront.domain.ApiKeyHasher
import com.kazemieh.rasteh.storefront.domain.FeedPushRow
import com.kazemieh.rasteh.storefront.persistence.MerchantFeedConnectionEntity
import com.kazemieh.rasteh.storefront.persistence.MerchantFeedConnectionRepository
import com.kazemieh.rasteh.storefront.persistence.MerchantFeedSyncRunEntity
import com.kazemieh.rasteh.storefront.persistence.MerchantFeedSyncRunRepository
import com.kazemieh.rasteh.substitution.domain.SubstitutionStatus
import com.kazemieh.rasteh.substitution.persistence.SubstitutionProposalEntity
import com.kazemieh.rasteh.substitution.persistence.SubstitutionProposalRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.domain.Specification
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional

class CrossModuleHooksWave2Test {
    private val fixedInstant = Instant.parse("2026-12-28T10:00:00Z")
    private val fixedClock = Clock.fixed(fixedInstant, ZoneOffset.UTC)
    private val now = OffsetDateTime.now(fixedClock)

    @Test
    fun `search ranks sponsored top (max 2) and boosts reliable sellers over at-risk sellers`() {
        val shops = mockk<ShopRepository>()
        val products = mockk<ShopProductRepository>()
        val health = mockk<SellerHealthSnapshotRepository>()
        val sponsored = mockk<SponsoredPlacementRepository>()

        val shopAtRisk = ShopEntity(id = 1L, name = "AtRisk", status = ShopStatus.APPROVED)
        val shopReliable = ShopEntity(id = 2L, name = "Reliable", status = ShopStatus.APPROVED)
        val shopSponsored = ShopEntity(id = 3L, name = "Sponsored", status = ShopStatus.APPROVED)

        val pAtRisk = ShopProductEntity(id = 30L, shop = shopAtRisk, name = "Cable", price = BigDecimal(1000))
        val pReliable = ShopProductEntity(id = 10L, shop = shopReliable, name = "Cable Pro", price = BigDecimal(1000))
        val pSponsored = ShopProductEntity(id = 20L, shop = shopSponsored, name = "Cable Ad", price = BigDecimal(1000))

        every { products.findAll(any<Specification<ShopProductEntity>>(), any<Sort>()) } returns listOf(pAtRisk, pSponsored, pReliable)
        every { sponsored.findAllByActiveTrueAndStartsAtLessThanEqualAndEndsAtGreaterThanEqual(any(), any()) } returns listOf(
            SponsoredPlacementEntity(id = 1L, shopLocationId = 3L, offerId = 20L, active = true, startsAt = now.minusHours(1), endsAt = now.plusHours(1)),
        )
        every { health.findAllById(any<Iterable<Long>>()) } returns listOf(
            SellerHealthSnapshotEntity(shopLocationId = 1L, tier = "STANDARD"),
            SellerHealthSnapshotEntity(shopLocationId = 2L, tier = "TOP_LOCAL"),
            SellerHealthSnapshotEntity(shopLocationId = 3L, tier = "STANDARD"),
        )

        val service = SearchService(shops, products, health, sponsored)
        val result = service.searchProducts("cable", null, null, null, null, null, null)

        assertThat(result.map { it.id }).containsExactly(20L, 10L, 30L)
    }

    @Test
    fun `storefront feed push syncs valid rows into shop_products`() {
        val connections = mockk<MerchantFeedConnectionRepository>()
        val runs = mockk<MerchantFeedSyncRunRepository>()
        val products = mockk<ShopProductRepository>()
        val shops = mockk<ShopRepository>()
        val shop = ShopEntity(id = 5L, name = "Shop 5", status = ShopStatus.APPROVED)
        val existing = ShopProductEntity(id = 11L, shop = shop, name = "Router X", price = BigDecimal(500), stock = 1)
        val rawKey = "rst_valid_key"

        every { connections.findAllByShopLocationIdAndActiveTrue(5L) } returns listOf(
            MerchantFeedConnectionEntity(id = 1L, shopLocationId = 5L, apiKeyHash = ApiKeyHasher.sha256Hex(rawKey), active = true),
        )
        every { connections.save(any()) } answers { firstArg() }
        every { runs.save(any()) } answers { firstArg<MerchantFeedSyncRunEntity>().apply { id = 1L } }
        every { shops.findById(5L) } returns Optional.of(shop)
        every { products.findAllByShopIdOrderByIdDesc(5L) } returns listOf(existing)
        val savedProducts = mutableListOf<ShopProductEntity>()
        every { products.save(any()) } answers {
            firstArg<ShopProductEntity>().also { savedProducts += it }
        }

        val service = StorefrontFeedService(
            connections, runs, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            fixedClock, products, shops,
        )
        val report = service.processApiPushBatch(
            shopLocationId = 5L,
            rawApiKey = rawKey,
            rows = listOf(
                FeedPushRow("SKU-1", "Router X", 99000L, 7),
                FeedPushRow("SKU-2", "New Switch", 45000L, 0),
                FeedPushRow("SKU-BAD", "", -5L, 1),
            ),
        )

        assertThat(report.succeededCount).isEqualTo(2)
        assertThat(report.failedCount).isEqualTo(1)
        assertThat(savedProducts).hasSize(2)
        assertThat(existing.price).isEqualTo(BigDecimal.valueOf(99000L))
        assertThat(existing.stock).isEqualTo(7)
        assertThat(existing.active).isTrue()
        val created = savedProducts.first { it.name == "New Switch" }
        assertThat(created.price).isEqualTo(BigDecimal.valueOf(45000L))
        assertThat(created.active).isFalse()
    }

    @Test
    fun `guarantee claim and high-severity chat safety flag open moderation cases`() {
        val platform = mockk<PlatformService>(relaxed = true)
        val claimRepo = mockk<GuaranteeClaimRepository>()
        every { claimRepo.save(any()) } answers { firstArg<GuaranteeClaimEntity>().apply { id = 42L } }

        val scorecard = SellerScorecardService(mockk(relaxed = true), mockk(relaxed = true), claimRepo, fixedClock, platform)
        scorecard.openGuaranteeClaim(7L, 10L, GuaranteeReferenceType.ORDER, 99L, "Item not as described")

        verify(exactly = 1) {
            platform.openModerationCase(
                queueType = ModerationQueueType.REPORT,
                targetId = "guarantee-claim:42",
                severity = ModerationSeverity.HIGH,
                auditNote = any(),
            )
        }

        val flags = mockk<ChatSafetyFlagRepository>()
        every { flags.save(any()) } answers { firstArg() }
        val safety = ChatSafetyService(
            blockRepository = mockk(relaxed = true),
            flagRepository = flags,
            contactPrivacyRepository = mockk(relaxed = true),
            safeDealRepository = mockk(relaxed = true),
            escrowPartnerAdapter = FailClosedEscrowPartnerAdapter(),
            partnerEscrowEnabled = false,
            clock = fixedClock,
            platformService = platform,
        )
        safety.scanAndRecordMessage(88L, 123L, 55L, "لطفا بیعانه به این لینک پرداخت واریز کنید https://phish.example/pay")

        verify(atLeast = 1) {
            platform.openModerationCase(
                queueType = ModerationQueueType.CHAT,
                targetId = "chat-conv:88:msg:123",
                severity = ModerationSeverity.HIGH,
                auditNote = any(),
            )
        }
    }

    @Test
    fun `POD verification transitions READY marketplace order to COMPLETED`() {
        val shipments = mockk<FulfillmentShipmentRepository>()
        val orders = mockk<MarketplaceOrderRepository>()
        val rawPod = "123456"
        val shipment = FulfillmentShipmentEntity(
            id = 5L,
            orderId = 77L,
            shopLocationId = 10L,
            status = ShipmentStatus.IN_TRANSIT.name,
            podCodeHash = PodCodeVerifier.sha256Hex(rawPod),
        )
        val order = MarketplaceOrderEntity(id = 77L, status = OrderStatus.READY)
        every { shipments.findById(5L) } returns Optional.of(shipment)
        every { shipments.save(any()) } answers { firstArg() }
        every { orders.findById(77L) } returns Optional.of(order)
        val savedOrder = slot<MarketplaceOrderEntity>()
        every { orders.save(capture(savedOrder)) } answers { firstArg() }

        val service = LocalLogisticsService(
            zoneRepository = mockk(relaxed = true),
            shipmentRepository = shipments,
            webhookEventRepository = mockk(relaxed = true),
            courierPartnerAdapter = mockk(relaxed = true),
            partnerCourierEnabled = false,
            webhookSecret = "",
            clock = fixedClock,
            marketplaceOrderRepository = orders,
        )
        val delivered = service.verifyPodAndDeliver(5L, rawPod)

        assertThat(delivered.status).isEqualTo(ShipmentStatus.DELIVERED.name)
        assertThat(savedOrder.captured.status).isEqualTo(OrderStatus.COMPLETED)
    }

    @Test
    fun `lifecycle scheduler expires ended flash deals, placements, substitutions, and offer cards`() {
        val deal = LocalFlashDealEntity(id = 1L, active = true, endsAt = now.minusMinutes(1))
        val placement = SponsoredPlacementEntity(id = 2L, active = true, endsAt = now.minusMinutes(1))
        val sub = SubstitutionProposalEntity(id = 3L, status = SubstitutionStatus.PENDING.name, expiresAt = now.minusMinutes(1))
        val card = ChatOfferCardEntity(id = 4L, status = "SENT", expiresAt = now.minusMinutes(1))

        val dealRepo = mockk<LocalFlashDealRepository>(relaxed = true)
        val placementRepo = mockk<SponsoredPlacementRepository>(relaxed = true)
        val subRepo = mockk<SubstitutionProposalRepository>(relaxed = true)
        val cardRepo = mockk<ChatOfferCardRepository>(relaxed = true)

        every { dealRepo.findAllByActiveTrueAndEndsAtBefore(now) } returns listOf(deal)
        every { placementRepo.findAllByActiveTrueAndEndsAtBefore(now) } returns listOf(placement)
        every { subRepo.findAllByStatusAndExpiresAtBefore(SubstitutionStatus.PENDING.name, now) } returns listOf(sub)
        every { cardRepo.findAllByStatusAndExpiresAtBefore("SENT", now) } returns listOf(card)

        val scheduler = BenchmarkLifecycleScheduler(dealRepo, placementRepo, subRepo, cardRepo, fixedClock)
        scheduler.runExpirySweepScheduled()

        assertThat(deal.active).isFalse()
        assertThat(placement.active).isFalse()
        assertThat(sub.status).isEqualTo(SubstitutionStatus.EXPIRED.name)
        assertThat(sub.decidedAt).isEqualTo(now)
        assertThat(card.status).isEqualTo("EXPIRED")
    }
}
