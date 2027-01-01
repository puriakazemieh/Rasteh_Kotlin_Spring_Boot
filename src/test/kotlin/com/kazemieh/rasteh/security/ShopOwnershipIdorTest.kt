package com.kazemieh.rasteh.security

import com.kazemieh.rasteh.basket.api.BasketOptimizerController
import com.kazemieh.rasteh.basket.api.SetOfferSpecRequest
import com.kazemieh.rasteh.basket.application.BasketOptimizerService
import com.kazemieh.rasteh.chattools.api.AddQuickReplyRequest
import com.kazemieh.rasteh.chattools.api.ChatToolsController
import com.kazemieh.rasteh.chattools.api.SendOfferCardRequest
import com.kazemieh.rasteh.chattools.application.ChatToolsService
import com.kazemieh.rasteh.ecosystem.api.CreateLocalFlashDealRequest
import com.kazemieh.rasteh.ecosystem.api.CreateSponsoredPlacementRequest
import com.kazemieh.rasteh.ecosystem.api.EcosystemPromotionController
import com.kazemieh.rasteh.ecosystem.api.InstallPartnerPluginRequest
import com.kazemieh.rasteh.ecosystem.application.EcosystemPromotionService
import com.kazemieh.rasteh.ecosystem.persistence.*
import com.kazemieh.rasteh.identity.authorization.AuthorizationService
import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.identity.membership.persistence.PlatformRoleGrantRepository
import com.kazemieh.rasteh.identity.membership.persistence.ShopMembershipRepository
import com.kazemieh.rasteh.identity.membership.persistence.entity.MembershipStatus
import com.kazemieh.rasteh.identity.membership.persistence.entity.ShopMembershipEntity
import com.kazemieh.rasteh.identity.membership.persistence.entity.ShopMembershipRole
import com.kazemieh.rasteh.identity.persistence.entity.UserEntity
import com.kazemieh.rasteh.insights.api.DemandRadarController
import com.kazemieh.rasteh.insights.application.DemandRadarService
import com.kazemieh.rasteh.logistics.api.CreateDeliveryZoneRequest
import com.kazemieh.rasteh.logistics.api.CreateShipmentRequest
import com.kazemieh.rasteh.logistics.api.LocalLogisticsController
import com.kazemieh.rasteh.logistics.api.VerifyPodRequest
import com.kazemieh.rasteh.logistics.application.LocalLogisticsService
import com.kazemieh.rasteh.marketplace.order.MarketplaceOrderRepository
import com.kazemieh.rasteh.marketplace.order.entity.MarketplaceOrderEntity
import com.kazemieh.rasteh.marketplace.persistence.ShopProductRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopProductEntity
import com.kazemieh.rasteh.safety.api.ChatSafetyController
import com.kazemieh.rasteh.safety.api.UpdateContactPrivacyRequest
import com.kazemieh.rasteh.safety.application.ChatSafetyService
import com.kazemieh.rasteh.shared.error.ProductNotFoundException
import com.kazemieh.rasteh.shared.error.ShopAccessDeniedException
import com.kazemieh.rasteh.shared.security.ShopOwnershipGuard
import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.storefront.api.*
import com.kazemieh.rasteh.storefront.application.FeedPushReport
import com.kazemieh.rasteh.storefront.application.StorefrontFeedService
import com.kazemieh.rasteh.storefront.domain.ApiKeyHasher
import com.kazemieh.rasteh.storefront.domain.FeedSyncStatus
import com.kazemieh.rasteh.storefront.domain.MerchantFeedType
import com.kazemieh.rasteh.storefront.persistence.*
import com.kazemieh.rasteh.substitution.api.ProposeSubstitutionRequest
import com.kazemieh.rasteh.substitution.api.SubstitutionController
import com.kazemieh.rasteh.substitution.application.SubstitutionService
import com.kazemieh.rasteh.surplus.api.PublishSurplusBagRequest
import com.kazemieh.rasteh.surplus.api.SurplusBagController
import com.kazemieh.rasteh.surplus.application.SurplusBagService
import com.kazemieh.rasteh.surplus.domain.SurplusConditionType
import com.kazemieh.rasteh.wholesale.api.SaveWholesaleTiersRequest
import com.kazemieh.rasteh.wholesale.api.WholesaleController
import com.kazemieh.rasteh.wholesale.application.WholesaleService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import java.time.OffsetDateTime
import java.util.Optional

class ShopOwnershipIdorTest {
    private val vendorA = UserPrincipal(101L, "vendorA", "hash", "VENDOR", true)
    private val vendorB = UserPrincipal(202L, "vendorB", "hash", "VENDOR", true)
    private val bareVendor = UserPrincipal(303L, "bareVendor", "hash", "VENDOR", true)
    private val catalogMember = UserPrincipal(404L, "memberA", "hash", "VENDOR", true)
    private val revokedMember = UserPrincipal(505L, "revokedA", "hash", "VENDOR", true)
    private val admin = UserPrincipal(900L, "admin", "hash", "ADMIN", true)
    private val superAdmin = UserPrincipal(901L, "super", "hash", "SUPERADMIN", true)

    private val shopA = ShopEntity(id = 10L, owner = UserEntity(id = vendorA.id))
    private val shopB = ShopEntity(id = 20L, owner = UserEntity(id = vendorB.id))

    private lateinit var grants: PlatformRoleGrantRepository
    private lateinit var memberships: ShopMembershipRepository
    private lateinit var shops: ShopRepository
    private lateinit var products: ShopProductRepository
    private lateinit var orders: MarketplaceOrderRepository
    private lateinit var authorization: AuthorizationService
    private lateinit var guard: ShopOwnershipGuard

    @BeforeEach
    fun setUp() {
        grants = mockk()
        memberships = mockk()
        shops = mockk()
        products = mockk()
        orders = mockk()

        every { grants.findAllByUserIdAndActiveTrue(any()) } returns emptyList()
        every { memberships.findAllByUserIdAndStatus(any(), MembershipStatus.ACTIVE) } returns emptyList()
        every { memberships.findAllByUserIdAndStatus(catalogMember.id, MembershipStatus.ACTIVE) } returns listOf(
            ShopMembershipEntity(shopId = shopA.id, userId = catalogMember.id, role = ShopMembershipRole.CATALOG_EDITOR, status = MembershipStatus.ACTIVE),
        )
        // Revoked member deliberately has NO ACTIVE memberships (only REVOKED in DB).
        every { memberships.findAllByUserIdAndStatus(revokedMember.id, MembershipStatus.ACTIVE) } returns emptyList()

        every { shops.findById(shopA.id) } returns Optional.of(shopA)
        every { shops.findById(shopB.id) } returns Optional.of(shopB)
        every { shops.findById(999L) } returns Optional.empty()
        every { shops.countByOwnerId(vendorA.id) } returns 1L
        every { shops.countByOwnerId(bareVendor.id) } returns 0L
        every { shops.countByOwnerId(catalogMember.id) } returns 0L
        every { shops.countByOwnerId(revokedMember.id) } returns 0L

        every { products.findById(1001L) } returns Optional.of(ShopProductEntity(id = 1001L, shop = shopA))
        every { products.findById(2002L) } returns Optional.of(ShopProductEntity(id = 2002L, shop = shopB))
        every { products.findById(9999L) } returns Optional.empty()

        every { orders.findById(5001L) } returns Optional.of(MarketplaceOrderEntity(id = 5001L, shop = shopA))
        every { orders.findById(6002L) } returns Optional.of(MarketplaceOrderEntity(id = 6002L, shop = shopB))
        every { orders.findById(9999L) } returns Optional.empty()

        authorization = AuthorizationService(grants, memberships)
        guard = ShopOwnershipGuard(shops, memberships, authorization, products, orders)
    }

    @Test
    fun `owner can manage own shop and is denied on other shop with 403`() {
        assertThatCode { guard.assertCanManageShop(vendorA, shopA.id) }.doesNotThrowAnyException()
        assertThatThrownBy { guard.assertCanManageShop(vendorA, shopB.id) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
            .extracting("httpStatus")
            .isEqualTo(HttpStatus.FORBIDDEN)
    }

    @Test
    fun `active membership enforces capability matrix and revoked membership is denied`() {
        assertThatCode { guard.assertCanManageShop(catalogMember, shopA.id, Capability.SHOP_CATALOG_WRITE) }
            .doesNotThrowAnyException()
        assertThatCode { guard.assertCanManageShop(catalogMember, shopA.id, Capability.SHOP_VIEW_INTERNAL) }
            .doesNotThrowAnyException()
        assertThatThrownBy { guard.assertCanManageShop(catalogMember, shopA.id, Capability.SHOP_ORDER_OPERATE) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { guard.assertCanManageShop(catalogMember, shopA.id, Capability.SHOP_MEMBERSHIP_MANAGE) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { guard.assertCanManageShop(catalogMember, shopB.id, Capability.SHOP_CATALOG_WRITE) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { guard.assertCanManageShop(revokedMember, shopA.id, Capability.SHOP_CATALOG_WRITE) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
    }

    @Test
    fun `admin and superadmin bypass ownership check on any shop`() {
        assertThatCode { guard.assertCanManageShop(admin, shopB.id, Capability.SHOP_MEMBERSHIP_MANAGE) }
            .doesNotThrowAnyException()
        assertThatCode { guard.assertCanManageShop(superAdmin, shopB.id, Capability.SHOP_ORDER_OPERATE) }
            .doesNotThrowAnyException()
    }

    @Test
    fun `body-spoofed shopLocationId on order and product endpoints is rejected`() {
        assertThatCode { guard.assertCanManageOrderShop(vendorA, 5001L, shopA.id) }.doesNotThrowAnyException()
        assertThatThrownBy { guard.assertCanManageOrderShop(vendorA, 6002L, shopA.id) }
            .isInstanceOf(ShopAccessDeniedException::class.java)

        assertThatCode { guard.assertCanManageProductShop(vendorA, 1001L, shopA.id) }.doesNotThrowAnyException()
        assertThatThrownBy { guard.assertCanManageProductShop(vendorA, 2002L, shopA.id) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
    }

    @Test
    fun `offer product guard fails closed for missing or foreign product`() {
        assertThatCode { guard.assertCanManageOfferProduct(vendorA, 1001L) }.doesNotThrowAnyException()
        assertThatThrownBy { guard.assertCanManageOfferProduct(vendorA, 2002L) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { guard.assertCanManageOfferProduct(vendorA, 9999L) }
            .isInstanceOf(ProductNotFoundException::class.java)
        assertThatCode { guard.assertCanManageOfferProduct(admin, 9999L) }.doesNotThrowAnyException()
    }

    @Test
    fun `active vendor guard blocks bare vendor with zero shops and memberships`() {
        assertThatCode { guard.assertIsActiveVendor(vendorA) }.doesNotThrowAnyException()
        assertThatCode { guard.assertIsActiveVendor(catalogMember) }.doesNotThrowAnyException()
        assertThatCode { guard.assertIsActiveVendor(admin) }.doesNotThrowAnyException()
        assertThatThrownBy { guard.assertIsActiveVendor(bareVendor) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { guard.assertIsActiveVendor(revokedMember) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
    }

    @Test
    fun `all 10 controllers reject cross-shop vendor mutations and preserve feed-push api-key flow`() {
        val now = OffsetDateTime.now()

        // 1. StorefrontFeedController
        val storefrontService = mockk<StorefrontFeedService>(relaxed = true)
        val storefrontCtrl = StorefrontFeedController(storefrontService, guard)
        assertThatThrownBy {
            storefrontCtrl.createFeedConnection(vendorA, shopB.id, CreateFeedConnectionRequest(MerchantFeedType.API_PUSH))
        }.isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { storefrontCtrl.listSyncRuns(vendorA, shopB.id) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { storefrontCtrl.upsertStory(vendorA, shopB.id, UpsertShopStoryRequest("t", "s")) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { storefrontCtrl.addPortfolio(vendorA, shopB.id, CreatePortfolioRequest("p")) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { storefrontCtrl.createCollection(vendorA, shopB.id, CreateCollectionRequest("c")) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        // Own shop succeeds & feed-push stays API-key-scoped (no UserPrincipal)
        assertThatCode { storefrontCtrl.upsertStory(vendorA, shopA.id, UpsertShopStoryRequest("t", "s")) }
            .doesNotThrowAnyException()
        every { storefrontService.processApiPushBatch(shopB.id, "key-b", emptyList()) } returns
            FeedPushReport(1L, shopB.id, FeedSyncStatus.SUCCESS, 0, 0, 0, emptyList(), now)
        storefrontCtrl.pushFeedBatch(shopB.id, "key-b", FeedPushBatchRequest(emptyList()))
        verify(exactly = 1) { storefrontService.processApiPushBatch(shopB.id, "key-b", emptyList()) }

        // 2. LocalLogisticsController
        val logisticsService = mockk<LocalLogisticsService>(relaxed = true)
        every { logisticsService.getShipmentShopLocationId(77L) } returns shopB.id
        val logisticsCtrl = LocalLogisticsController(logisticsService, guard)
        assertThatThrownBy { logisticsCtrl.createZone(vendorA, shopB.id, CreateDeliveryZoneRequest("Center")) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { logisticsCtrl.createShipment(vendorA, CreateShipmentRequest(orderId = 6002L, shopLocationId = shopA.id)) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { logisticsCtrl.verifyPod(vendorA, 77L, VerifyPodRequest("123456")) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        verify(exactly = 0) { logisticsService.verifyPodAndDeliver(any(), any()) }

        // 3. ChatSafetyController
        val safetyCtrl = ChatSafetyController(mockk<ChatSafetyService>(relaxed = true), guard, mockk())
        assertThatThrownBy { safetyCtrl.updateContactPrivacy(vendorA, shopB.id, UpdateContactPrivacyRequest()) }
            .isInstanceOf(ShopAccessDeniedException::class.java)

        // 4. EcosystemPromotionController
        val ecoService = mockk<EcosystemPromotionService>(relaxed = true)
        val ecoCtrl = EcosystemPromotionController(ecoService, guard)
        assertThatThrownBy {
            ecoCtrl.createPlacement(vendorA, shopB.id, CreateSponsoredPlacementRequest(1L, true, false, true, startsAt = now, endsAt = now.plusDays(1)))
        }.isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { ecoCtrl.listPlacements(vendorA, shopB.id) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy {
            ecoCtrl.createFlashDeal(vendorA, shopB.id, CreateLocalFlashDealRequest(1L, true, false, true, 1000L, 800L, listOf(1000L), now, now.plusDays(1)))
        }.isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { ecoCtrl.installPlugin(vendorA, shopB.id, InstallPartnerPluginRequest(1L, listOf("catalog:read"))) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { ecoCtrl.revokePlugin(vendorA, shopB.id, 55L) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy { ecoCtrl.listPlugins(vendorA, shopB.id) }
            .isInstanceOf(ShopAccessDeniedException::class.java)

        // 5. SubstitutionController
        val subCtrl = SubstitutionController(mockk<SubstitutionService>(relaxed = true), guard)
        assertThatThrownBy {
            subCtrl.propose(vendorA, 6002L, ProposeSubstitutionRequest(shopA.id, 1L, 2L, "Alt", 1000L, 1000L, now.plusHours(2)))
        }.isInstanceOf(ShopAccessDeniedException::class.java)

        // 6. SurplusBagController
        val surplusCtrl = SurplusBagController(mockk<SurplusBagService>(relaxed = true), guard)
        assertThatThrownBy {
            surplusCtrl.publish(vendorA, PublishSurplusBagRequest(shopB.id, "Bag", SurplusConditionType.FRESH_SURPLUS, "", 50000L, 20000L, 3, now, now.plusHours(3)))
        }.isInstanceOf(ShopAccessDeniedException::class.java)

        // 7. WholesaleController
        val wholesaleCtrl = WholesaleController(mockk<WholesaleService>(relaxed = true), guard)
        assertThatThrownBy {
            wholesaleCtrl.saveTiers(vendorA, 2002L, SaveWholesaleTiersRequest(shopA.id, emptyList()))
        }.isInstanceOf(ShopAccessDeniedException::class.java)

        // 8. ChatToolsController
        val chatToolsCtrl = ChatToolsController(mockk<ChatToolsService>(relaxed = true), guard)
        assertThatThrownBy { chatToolsCtrl.addQuickReply(vendorA, shopB.id, AddQuickReplyRequest("hi", "Hi", "Hello")) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        assertThatThrownBy {
            chatToolsCtrl.sendOfferCard(vendorA, SendOfferCardRequest(1L, shopB.id, 2002L, "Offer", 10000L, 1, now.plusHours(1)))
        }.isInstanceOf(ShopAccessDeniedException::class.java)

        // 9. DemandRadarController
        val radarCtrl = DemandRadarController(mockk<DemandRadarService>(relaxed = true), guard)
        assertThatThrownBy { radarCtrl.getDemandRadar(bareVendor, 1L) }
            .isInstanceOf(ShopAccessDeniedException::class.java)

        // 10. BasketOptimizerController
        val basketCtrl = BasketOptimizerController(mockk<BasketOptimizerService>(relaxed = true), guard)
        assertThatThrownBy { basketCtrl.setOfferSpec(vendorA, 2002L, SetOfferSpecRequest("color", null, "black")) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
    }

    @Test
    fun `ecosystem revokeInstallation blocks cross-shop installationId mismatch`() {
        val installations = mockk<PartnerInstallationRepository>()
        every { installations.findById(55L) } returns Optional.of(
            PartnerInstallationEntity(id = 55L, partnerId = 1L, shopLocationId = shopB.id),
        )
        val ecoService = EcosystemPromotionService(
            placementRepository = mockk(),
            flashDealRepository = mockk(),
            partnerRepository = mockk(),
            installationRepository = installations,
            auditLogRepository = mockk(),
        )

        assertThatThrownBy { ecoService.revokeInstallation(55L, expectedShopLocationId = shopA.id) }
            .isInstanceOf(ShopAccessDeniedException::class.java)
        verify(exactly = 0) { installations.save(any()) }
    }

    @Test
    fun `feed-push api-key remains isolated per shop`() {
        val connections = mockk<MerchantFeedConnectionRepository>()
        val rawKeyA = "rk_shop_a_secret"
        val hashA = ApiKeyHasher.sha256Hex(rawKeyA)
        every { connections.findAllByShopLocationIdAndActiveTrue(shopB.id) } returns listOf(
            MerchantFeedConnectionEntity(id = 2L, shopLocationId = shopB.id, apiKeyHash = ApiKeyHasher.sha256Hex("rk_shop_b_secret"), active = true),
        )
        every { connections.findAllByShopLocationIdAndActiveTrue(shopA.id) } returns listOf(
            MerchantFeedConnectionEntity(id = 1L, shopLocationId = shopA.id, apiKeyHash = hashA, active = true),
        )
        val service = StorefrontFeedService(
            connectionRepository = connections,
            syncRunRepository = mockk(relaxed = true),
            storyRepository = mockk(relaxed = true),
            portfolioRepository = mockk(relaxed = true),
            collectionRepository = mockk(relaxed = true),
        )

        assertThatThrownBy { service.processApiPushBatch(shopB.id, rawKeyA, emptyList()) }
            .isInstanceOf(SecurityException::class.java)
    }
}
