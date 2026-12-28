package com.kazemieh.rasteh.shared.security

import com.kazemieh.rasteh.identity.authorization.AuthorizationService
import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.identity.membership.persistence.ShopMembershipRepository
import com.kazemieh.rasteh.identity.membership.persistence.entity.MembershipStatus
import com.kazemieh.rasteh.marketplace.order.MarketplaceOrderRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopProductRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.shared.error.ProductNotFoundException
import com.kazemieh.rasteh.shared.error.ShopAccessDeniedException
import org.springframework.stereotype.Component

/**
 * Reusable per-shop ownership and membership guard against IDOR across vendor/admin APIs.
 *
 * Reuses [AuthorizationService] (platform grants + active `shop_memberships` capability matrix)
 * and falls back to direct `shops.owner_user_id` ownership so legacy shop owners without a
 * backfilled membership row can still manage only their own shop.
 */
@Component
class ShopOwnershipGuard(
    private val shopRepository: ShopRepository,
    private val membershipRepository: ShopMembershipRepository,
    private val authorizationService: AuthorizationService,
    private val shopProductRepository: ShopProductRepository,
    private val marketplaceOrderRepository: MarketplaceOrderRepository,
) {
    /**
     * Allows access if the caller:
     * 1. Has Spring Security `ROLE_ADMIN` or `ROLE_SUPERADMIN`, OR
     * 2. Has [requiredCapability] on [shopLocationId] via [AuthorizationService]
     *    (platform grant or `ACTIVE` shop membership with a role granting that capability), OR
     * 3. Is the direct owner (`shop.owner.id == principal.id`) of [shopLocationId].
     *
     * Otherwise throws [ShopAccessDeniedException] (HTTP 403).
     */
    fun assertCanManageShop(
        principal: UserPrincipal,
        shopLocationId: Long,
        requiredCapability: Capability = Capability.SHOP_CATALOG_WRITE,
    ) {
        if (isPlatformAdmin(principal)) return
        if (authorizationService.can(principal.id, requiredCapability, shopLocationId)) return

        val shop = shopRepository.findById(shopLocationId).orElse(null)
        if (shop?.owner?.id == principal.id) return

        throw ShopAccessDeniedException(shopLocationId)
    }

    /**
     * Prevents body-spoofing of [claimedShopLocationId] when mutating an order-scoped resource:
     * verifies the caller manages [claimedShopLocationId] first (fail closed without leaking
     * order existence), then rejects if an existing marketplace order belongs to a different shop.
     */
    fun assertCanManageOrderShop(
        principal: UserPrincipal,
        orderId: Long,
        claimedShopLocationId: Long,
        requiredCapability: Capability = Capability.SHOP_ORDER_OPERATE,
    ) {
        if (isPlatformAdmin(principal)) return
        assertCanManageShop(principal, claimedShopLocationId, requiredCapability)

        val order = marketplaceOrderRepository.findById(orderId).orElse(null) ?: return
        val actualShopId = order.shop?.id
        if (actualShopId != null && actualShopId != claimedShopLocationId) {
            throw ShopAccessDeniedException(actualShopId)
        }
    }

    /**
     * Prevents body-spoofing of [claimedShopLocationId] when mutating a product/offer-scoped resource:
     * verifies the caller manages [claimedShopLocationId] first, then rejects if an existing
     * shop product belongs to a different shop.
     */
    fun assertCanManageProductShop(
        principal: UserPrincipal,
        productId: Long,
        claimedShopLocationId: Long,
        requiredCapability: Capability = Capability.SHOP_CATALOG_WRITE,
    ) {
        if (isPlatformAdmin(principal)) return
        assertCanManageShop(principal, claimedShopLocationId, requiredCapability)

        val product = shopProductRepository.findById(productId).orElse(null) ?: return
        val actualShopId = product.shop?.id
        if (actualShopId != null && actualShopId != claimedShopLocationId) {
            throw ShopAccessDeniedException(actualShopId)
        }
    }

    /**
     * Resolves ownership directly from a product/offer ID when no shop ID is present in the route.
     * Platform admins bypass; otherwise the product must exist and belong to a shop the caller manages.
     */
    fun assertCanManageOfferProduct(
        principal: UserPrincipal,
        productId: Long,
        requiredCapability: Capability = Capability.SHOP_CATALOG_WRITE,
    ) {
        if (isPlatformAdmin(principal)) return
        val product = shopProductRepository.findById(productId)
            .orElseThrow { ProductNotFoundException() }
        val shopId = product.shop?.id ?: throw ProductNotFoundException()
        assertCanManageShop(principal, shopId, requiredCapability)
    }

    /**
     * Used for cluster-level vendor insights where there is no single shop resource ID.
     * Requires platform admin OR owning/holding an active membership in at least one shop.
     */
    fun assertIsActiveVendor(principal: UserPrincipal) {
        if (isPlatformAdmin(principal)) return
        if (shopRepository.countByOwnerId(principal.id) > 0L) return
        if (membershipRepository.findAllByUserIdAndStatus(principal.id, MembershipStatus.ACTIVE).isNotEmpty()) return
        throw ShopAccessDeniedException(0L)
    }

    fun isPlatformAdmin(principal: UserPrincipal): Boolean =
        principal.authorities.any { it.authority == "ROLE_ADMIN" || it.authority == "ROLE_SUPERADMIN" }
}
