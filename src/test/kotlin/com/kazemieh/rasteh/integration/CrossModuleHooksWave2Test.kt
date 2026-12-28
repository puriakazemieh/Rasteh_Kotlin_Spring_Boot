package com.kazemieh.rasteh.integration

import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.canonical.persistence.entity.ShopLocationEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopOfferEntity
import com.kazemieh.rasteh.chattools.persistence.ChatOfferCardEntity
import com.kazemieh.rasteh.chattools.persistence.ChatOfferCardRepository
import com.kazemieh.rasteh.ecosystem.persistence.LocalFlashDealEntity
import com.kazemieh.rasteh.ecosystem.persistence.LocalFlashDealRepository
import com.kazemieh.rasteh.ecosystem.persistence.SponsoredPlacementEntity
import com.kazemieh.rasteh.ecosystem.persistence.SponsoredPlacementRepository
import com.kazemieh.rasteh.features.PriceAlertRepository
import com.kazemieh.rasteh.features.entity.PriceAlertEntity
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
import com.kazemieh.rasteh.platform.domain.NotificationChannel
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
import com.kazemieh.rasteh.shared.scheduling.DailyHealthAndAlertsScheduler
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
    fun `search ranks sponsored top with 20 percent cap and boosts reliable sellers over standard`() {
        val shops = mockk<ShopRepository>()
        val products = mockk<ShopProductRepository>()
        val health = mockk<SellerHealthSnapshotRepository>()
        val sponsored = mockk<SponsoredPlacementRepository>()

        val shopStandard = ShopEntity(id = 1L, name = "Standard", status = ShopStatus.APPROVED)
        val shopTop = ShopEntity(id = 2L, name = "Top", status = ShopStatus.APPROVED)
        val shopSp1 = ShopEntity(id = 3L, name = "Sp1", status = ShopStatus.APPROVED)
        val shopSp2 = ShopEntity(id = 4L, name = "Sp2", status = ShopStatus.APPROVED)

        val pStandard = ShopProductEntity(id = 30L, shop = shopStandard, name = "Cable", price = BigDecimal(1000))
        val pStandard2 = ShopProductEntity(id = 40L, shop = shopStandard, name = "Cable 2", price = BigDecimal(1000))
        val pTop = ShopProductEntity(id = 10L, shop = shopTop, name = "Cable Pro", price = BigDecimal(1000))
        val pSp1 = ShopProductEntity(id = 20L, shop = shopSp1, name = "Cable Ad 1", price = BigDecimal(1000))
        val pSp2 = ShopProductEntity(id = 21L, shop = shopSp2, name = "Cable Ad 2", price = BigDecimal(1000))

        // 5 total items -> strict 20% cap = max 1 sponsored at top, 2nd sponsored placed after organic
        every { products.findAll(any<Specification<ShopProductEntity>>(), any<Sort>()) } returns
            listOf(pStandard, pStandard2, pSp1, pSp2, pTop)
        every { sponsored.findAllByActiveTrueAndStartsAtLessThanEqualAndEndsAtGreaterThanEqual(any(), any()) } returns listOf(
            SponsoredPlacementEntity(id = 1L, shopLocationId = 3L, offerId = 20L, active = true, startsAt = now.minusHours(1), endsAt = now.plusHours(1)),
            SponsoredPlacementEntity(id = 2L, shopLocationId = 4L, offerId = 21L, active = true, startsAt = now.minusHours(1), endsAt = now.plusHours(1)),
        )
        every { health.findAllById(any<Iterable<Long>>()) } returns listOf(
            SellerHealthSnapshotEntity(shopLocationId = 1L, tier = "STANDARD"),
            SellerHealthSnapshotEntity(shopLocationId = 2L, tier = "TOP_LOCAL"),
            SellerHealthSnapshotEntity(shopLocationId = 3L, tier = "STANDARD"),
            SellerHealthSnapshotEntity(shopLocationId = 4L, tier = "STANDARD"),
        )

        val service = SearchService(shops, products, health, sponsored)
        val result = service.searchProducts("cable", null, null, null, null, null, null)

        assertThat(result.map { it.id }).containsExactly(20L, 10L, 40L, 30L, 21L)
    }

    @Test
    fun `storefront feed push syncs shop_products and renews canonical ShopOfferEntity freshness`() {
        val connections = mockk<MerchantFeedConnectionRepository>()
        val runs = mockk<MerchantFeedSyncRunRepository>()
        val products = mockk<ShopProductRepository>()
        val shops = mockk<ShopRepository>()
        val canonicalOffers = mockk<ShopOfferRepository>()
        val shop = ShopEntity(id = 5L, name = "Shop 5", status = ShopStatus.APPROVED)
        val existing = ShopProductEntity(id = 11L, shop = shop, name = "Router X", price = BigDecimal(500), stock = 1)
        val linkedOffer = ShopOfferEntity(externalShopProductId = 11L, priceMinorUnits = 500L, onHand = 1, stale = true, lastConfirmedAt = now.minusDays(5))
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
        every { canonicalOffers.findByExternalShopProductId(11L) } returns linkedOffer
        every { canonicalOffers.findByExternalShopProductId(match { it != 11L }) } returns null
        every { canonicalOffers.save(any()) } answers { firstArg() }

        val service = StorefrontFeedService(
            connections, runs, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            fixedClock, products, shops, canonicalOffers,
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
        assertThat(linkedOffer.stale).isFalse()
        assertThat(linkedOffer.lastConfirmedAt).isEqualTo(now)
        assertThat(linkedOffer.priceMinorUnits).isEqualTo(99000L)
        assertThat(linkedOffer.onHand).isEqualTo(7)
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

    @Test
    fun `daily scheduler recomputes seller health snapshots and triggers price drop alerts`() {
        val locRepo = mockk<CanonicalShopLocationRepository>()
        val offerRepo = mockk<ShopOfferRepository>()
        val scorecard = mockk<SellerScorecardService>(relaxed = true)
        val alertRepo = mockk<PriceAlertRepository>()
        val platform = mockk<PlatformService>(relaxed = true)

        val loc = ShopLocationEntity(externalShopId = 12L)
        every { locRepo.findAll() } returns listOf(loc)
        every { offerRepo.findAllByShopLocationIdAndActiveTrue(loc.id) } returns listOf(
            ShopOfferEntity(stale = false),
            ShopOfferEntity(stale = false),
            ShopOfferEntity(stale = true),
        )

        val pDropped = ShopProductEntity(id = 7L, price = BigDecimal(800), active = true)
        val pHigh = ShopProductEntity(id = 8L, price = BigDecimal(1500), active = true)
        val alertHit = PriceAlertEntity(id = 1L, userId = 42L, product = pDropped, targetPrice = BigDecimal(900), active = true)
        val alertMiss = PriceAlertEntity(id = 2L, userId = 43L, product = pHigh, targetPrice = BigDecimal(900), active = true)
        every { alertRepo.findAllByActiveTrue() } returns listOf(alertHit, alertMiss)
        every { alertRepo.save(any()) } answers { firstArg() }

        val daily = DailyHealthAndAlertsScheduler(locRepo, offerRepo, scorecard, alertRepo, platform)
        val snapshots = daily.recomputeSellerHealthSnapshots()
        val alertsFired = daily.sweepPriceAlerts()

        assertThat(snapshots).isEqualTo(1)
        verify(exactly = 1) {
            scorecard.computeAndSaveSnapshot(
                shopLocationId = 12L,
                freshOffersCount = 2,
                totalOffersCount = 3,
                responseMedianMinutes = 30,
                oosCancelCount = 0,
                totalOrdersCount = 0,
                verifiedVisits30d = 0,
            )
        }
        assertThat(alertsFired).isEqualTo(1)
        assertThat(alertHit.active).isFalse()
        assertThat(alertMiss.active).isTrue()
        verify(exactly = 1) {
            platform.enqueueNotification(
                recipientUserId = 42L,
                channel = NotificationChannel.IN_APP,
                templateKey = "PRICE_ALERT_DROP",
                dedupeKey = "price-alert:1:800",
                mandatory = false,
                payloadJson = any(),
            )
        }
    }
}
