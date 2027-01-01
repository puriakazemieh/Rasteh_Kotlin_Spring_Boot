package com.kazemieh.rasteh.canonical.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.kazemieh.rasteh.canonical.domain.CanonicalLegacyIds as Ids
import com.kazemieh.rasteh.canonical.domain.LegacyIrrMoney
import com.kazemieh.rasteh.canonical.domain.SaleMode
import com.kazemieh.rasteh.canonical.persistence.*
import com.kazemieh.rasteh.canonical.persistence.entity.*
import com.kazemieh.rasteh.identity.authorization.AuthorizationService
import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.marketplace.api.dto.CreateProductRequest
import com.kazemieh.rasteh.marketplace.api.dto.ProductResponse
import com.kazemieh.rasteh.marketplace.api.dto.UpdateProductRequest
import com.kazemieh.rasteh.marketplace.api.mapper.ProductMapper
import com.kazemieh.rasteh.marketplace.application.ShopProductService
import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.domain.ShopType
import com.kazemieh.rasteh.marketplace.persistence.ShopProductRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity
import com.kazemieh.rasteh.search.domain.PersianTextNormalizer
import com.kazemieh.rasteh.shared.error.*
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.util.UUID

/** Writes both representations in one transaction. Never infers a catalog merge from names. */
@Service
@Transactional
class MarketplacePublicationService(
    private val shops: ShopRepository,
    private val products: ShopProductRepository,
    private val marketplace: ShopProductService,
    private val organizations: MerchantOrganizationRepository,
    private val locations: CanonicalShopLocationRepository,
    private val catalog: CanonicalProductRepository,
    private val variants: CanonicalVariantRepository,
    private val offers: ShopOfferRepository,
    private val authorization: AuthorizationService,
    private val events: CatalogEventService,
    private val db: JdbcTemplate,
    private val json: ObjectMapper,
) {
    private fun conflict(): Nothing = throw ConflictException("Publication conflict", "PUBLICATION_CONFLICT")

    private fun checkedShop(actor: Long, id: Long): ShopEntity {
        authorization.require(actor, Capability.SHOP_CATALOG_WRITE, id)
        db.queryForList("select id from shops where id=? for update", id)
        val shop = shops.findById(id).orElseThrow { ShopNotFoundException(id) }
        if (shop.status != ShopStatus.APPROVED) throw ShopAccessDeniedException(id)
        return shop
    }

    fun publish(actor: Long, key: UUID, request: CreateProductRequest): ProductResponse {
        val shop = checkedShop(actor, request.shopId)
        val jpeg = com.kazemieh.rasteh.exchange.listingPhoto(request.photo)?.let {
            java.util.Base64.getDecoder().decode(it)
        }
        // Persist only the sanitized image. Never put EXIF or the original upload in the replay log.
        val body = json.writeValueAsString(request.copy(photo = null))
        val existing = db.queryForList(
            """select product_id, request_body = cast(? as jsonb) and jpeg is not distinct from cast(? as bytea) as matches from offer_publications
                where shop_id=? and actor_id=? and request_id=?""", body, jpeg, shop.id, actor, key,
        ).singleOrNull()
        if (existing != null) {
            if (existing["matches"] != true) conflict()
            val id = (existing["product_id"] as Number).toLong()
            if (archived(id)) conflict()
            return ProductMapper.toResponse(products.findById(id).orElseThrow { ProductNotFoundException() })
        }
        fun invalidPrice(p: BigDecimal) = p.signum() < 0 || p.stripTrailingZeros().scale() > 0 ||
            p > BigDecimal("999999999999999")
        if (request.stock < 0 || request.name.length > 180 || (request.categoryName?.length ?: 0) > 120 ||
            (request.emoji?.length ?: 0) > 16 || (request.description?.length ?: 0) > 5000 ||
            invalidPrice(request.price) || request.oldPrice?.let(::invalidPrice) == true ||
            (request.discountPercent ?: 0) !in 0..100 || request.imageUrl != null
        ) throw BadRequestException("Invalid product fields", "PUBLICATION_INVALID")

        val created = marketplace.create(actor, false, request)
        val item = products.findById(created.id).orElseThrow { ProductNotFoundException() }
        item.publicationKey = key
        if (jpeg != null) item.imageUrl = "/api/v1/offers/marketplace/${item.id}/photo"
        val response = ProductMapper.toResponse(item)
        val organizationId = Ids.merchantOrganization(shop.id)
        val locationId = Ids.shopLocation(shop.id)
        val owner = shop.owner?.id ?: conflict()
        val organization = organizations.findById(organizationId).orElseGet {
            organizations.saveAndFlush(MerchantOrganizationEntity(id = organizationId, externalShopId = shop.id,
                ownerUserId = owner, displayName = shop.name))
        }
        if (organization.externalShopId != shop.id || organization.ownerUserId != owner) conflict()
        val location = locations.findById(locationId).orElseGet {
            locations.saveAndFlush(ShopLocationEntity(id = locationId, merchantOrganizationId = organizationId,
                externalShopId = shop.id, externalLocationId = shop.location?.id, cityId = shop.location?.city?.id,
                name = shop.name, normalizedName = PersianTextNormalizer.normalize(shop.name), address = shop.address))
        }
        if (location.externalShopId != shop.id || location.merchantOrganizationId != organizationId) conflict()
        val productId = Ids.canonicalProductForShopProduct(response.id)
        val variantId = Ids.canonicalVariantForShopProduct(response.id)
        val offerId = Ids.offerForShopProduct(response.id)
        if (catalog.existsById(productId) || variants.existsById(variantId) || offers.existsById(offerId)) conflict()
        catalog.saveAndFlush(CanonicalProductEntity(id = productId, externalShopProductId = response.id,
            title = response.name, normalizedTitle = PersianTextNormalizer.normalize(response.name), description = response.description))
        variants.saveAndFlush(CanonicalVariantEntity(id = variantId, productId = productId,
            sku = "legacy-shop-product:${response.id}", title = response.name))
        val now = OffsetDateTime.now()
        val buyable = shop.type == ShopType.BUYABLE
        offers.saveAndFlush(ShopOfferEntity(id = offerId, shopLocationId = locationId, productId = productId,
            variantId = variantId, externalShopProductId = response.id, onHand = response.stock,
            // The seller form and direct order API take whole toman. Canonical offers carry IRR.
            priceMinorUnits = if (buyable) LegacyIrrMoney.toMinorUnits(response.price.movePointRight(1)) else null,
            saleMode = if (buyable) SaleMode.BUYABLE else SaleMode.SHOWCASE,
            lastConfirmedAt = now, expiresAt = now.plusDays(1)))
        events.record("OFFER_CREATED", offerId)
        db.update("""insert into offer_publications(shop_id,actor_id,request_id,product_id,request_body,jpeg)
            values(?,?,?,?,cast(? as jsonb),?)""", shop.id, actor, key, response.id, body, jpeg)
        return response
    }

    @Transactional(readOnly = true)
    fun photo(id: Long): ByteArray = db.queryForList(
        """select pub.jpeg from offer_publications pub join shop_products p on p.id=pub.product_id
            join shops s on s.id=p.shop_id
            where p.id=? and p.active and p.archived_at is null and s.status='APPROVED' and pub.jpeg is not null""",
        ByteArray::class.java, id,
    ).singleOrNull() ?: throw ProductNotFoundException()

    private fun archived(id: Long) = db.queryForObject(
        "select archived_at is not null from shop_products where id=?", Boolean::class.java, id,
    ) == true

    fun changeVisibility(actor: Long, id: Long, request: UpdateProductRequest): ProductResponse {
        if (request.active == null || request != UpdateProductRequest(active = request.active))
            throw BadRequestException("Only visibility may be changed", "VISIBILITY_REQUIRED")
        return setVisibility(actor, id, request.active, false)
    }

    fun archive(actor: Long, id: Long) {
        setVisibility(actor, id, false, true)
    }

    private fun setVisibility(actor: Long, id: Long, visible: Boolean, archive: Boolean): ProductResponse {
        val shopId = db.queryForList("select shop_id from shop_products where id=?", Long::class.javaObjectType, id)
            .singleOrNull() ?: throw ProductNotFoundException()
        checkedShop(actor, shopId)
        val item = products.findByIdForUpdate(id) ?: throw ProductNotFoundException()
        if (item.shop?.id != shopId || archived(id)) throw ProductNotFoundException()
        val linked = offers.findByExternalShopProductId(id)
        if (linked == null && item.publicationKey != null) conflict()
        if (linked != null) {
            val offer = offers.findLockedById(linked.id) ?: conflict()
            if (offer.shopLocationId != Ids.shopLocation(shopId) || offer.reserved != 0) conflict()
            offer.active = visible
            events.record(if (visible) "OFFER_ACTIVATED" else "OFFER_DEACTIVATED", offer.id)
        }
        item.active = visible
        if (archive) item.archivedAt = OffsetDateTime.now()
        products.flush()
        return ProductMapper.toResponse(item)
    }
}
