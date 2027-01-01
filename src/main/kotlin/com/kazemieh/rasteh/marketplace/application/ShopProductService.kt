package com.kazemieh.rasteh.marketplace.application

import com.kazemieh.rasteh.marketplace.api.dto.CreateProductRequest
import com.kazemieh.rasteh.marketplace.api.dto.ProductResponse
import com.kazemieh.rasteh.marketplace.api.dto.UpdateProductRequest
import com.kazemieh.rasteh.marketplace.api.mapper.ProductMapper
import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.persistence.ShopProductRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopProductEntity
import com.kazemieh.rasteh.shared.error.ProductNotFoundException
import com.kazemieh.rasteh.shared.error.ShopAccessDeniedException
import com.kazemieh.rasteh.shared.error.ShopNotFoundException
import com.kazemieh.rasteh.identity.authorization.AuthorizationService
import com.kazemieh.rasteh.identity.authorization.Capability
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ShopProductService(
    private val productRepository: ShopProductRepository,
    private val shopRepository: ShopRepository,
    private val jdbc: org.springframework.jdbc.core.JdbcTemplate,
    private val authorization: AuthorizationService,
) {

    // ===== عمومی (خواننده) =====

    /** کالاهایِ فعالِ یک فروشگاهِ تأییدشده. */
    @Transactional(readOnly = true)
    fun listPublicByShop(shopId: Long): List<ProductResponse> {
        val shop = shopRepository.findById(shopId).orElseThrow { ShopNotFoundException(shopId) }
        if (shop.status != ShopStatus.APPROVED) throw ShopNotFoundException(shopId)
        return productRepository.findAllByShopIdAndActiveTrueOrderByIdDesc(shopId).map(ProductMapper::toResponse)
    }

    /** «دیدن در فروشگاه‌های دیگر» — کالاهایِ هم‌نام در فروشگاه‌های تأییدشدهٔ دیگر (ارزان‌ترین اول). */
    @Transactional(readOnly = true)
    fun otherSellers(productId: Long): List<ProductResponse> {
        val product = productRepository.findById(productId).orElseThrow { ProductNotFoundException() }
        val shopId = product.shop?.id ?: return emptyList()
        return productRepository.findOtherSellers(product.name, shopId, ShopStatus.APPROVED).map(ProductMapper::toResponse)
    }

    /** جزئیاتِ یک کالا (فقط اگر فعال و فروشگاه تأییدشده باشد). */
    @Transactional(readOnly = true)
    fun getPublic(productId: Long): ProductResponse {
        val product = productRepository.findById(productId).orElseThrow { ProductNotFoundException() }
        val shop = product.shop
        if (!product.active || shop == null || shop.status != ShopStatus.APPROVED) {
            throw ProductNotFoundException()
        }
        val result = ProductMapper.toResponse(product)
        if (!result.purchasable || result.price.signum() <= 0) return result
        // Marketplace and catalog identifiers belong to separate namespaces.
        val variant = jdbc.queryForList(
            """select v.id from legacy_product_crosswalk x
                join products p on p.id=x.catalog_product_id and p.is_active
                join product_variants v on v.id=x.catalog_variant_id and v.product_id=p.id and v.is_active
                join inventory i on i.variant_id=v.id and i.on_hand>i.reserved
                where x.shop_product_id=? and x.status='APPROVED'
                  and coalesce(v.discounted_price, v.price)=?""",
            Long::class.javaObjectType, productId, result.price,
        ).singleOrNull()
        return result.copy(catalogVariantId = variant)
    }

    @Transactional(readOnly = true)
    fun comparison(productId: Long, origin: com.kazemieh.rasteh.discovery.application.MarketPoint?): List<ProductResponse> {
        val products = listOf(getPublic(productId)) + otherSellers(productId).take(49)
        return products.map { product ->
            val specs = jdbc.query("""select attr->>'name' as label, attr->>'value' as value
                from legacy_product_crosswalk x join products p on p.id=x.catalog_product_id and p.is_active
                cross join lateral jsonb_array_elements(case when jsonb_typeof(p.attributes)='array' then p.attributes else '[]'::jsonb end) attr
                where x.shop_product_id=? and x.status='APPROVED' and jsonb_typeof(attr)='object'""",
                { rs, _ -> rs.getString("label").orEmpty().trim() to rs.getString("value").orEmpty().trim() },
                product.id,
            ).filter { (label, value) -> label.isNotBlank() && value.isNotBlank() }.map { (label, value) ->
                com.kazemieh.rasteh.marketplace.api.dto.ComparisonSpec(
                    com.kazemieh.rasteh.search.domain.PersianTextNormalizer.normalize(label), label, value,
                )
            }.distinctBy { it.key }
            val distance = if (origin == null || product.shopId == null) null else jdbc.query(
                """select s.lat shop_lat,s.lng shop_lng,l.lat venue_lat,l.lng venue_lng
                    from shops legacy left join shop_locations_v1 s on s.external_shop_id=legacy.id
                    left join locations l on l.id=legacy.location_id where legacy.id=?""",
                { rs, _ ->
                    fun point(lat: String, lng: String) =
                        com.kazemieh.rasteh.discovery.application.MarketPoint.valid(
                            (rs.getObject(lat) as? Number)?.toDouble(), (rs.getObject(lng) as? Number)?.toDouble(),
                        )
                    point("shop_lat", "shop_lng") ?: point("venue_lat", "venue_lng")
                }, product.shopId,
            ).singleOrNull()?.let(origin::distanceMeters)
            product.copy(specifications = specs, sellerDistanceMeters = distance)
        }
    }

    // ===== ونـدور (نویسنده) =====

    /** همهٔ کالاهایِ فروشگاهِ خودِ ونـدور (شاملِ غیرفعال) — پنلِ مدیریتِ کالاها. */
    @Transactional(readOnly = true)
    fun listVendorByShop(userId: Long, isAdmin: Boolean, shopId: Long): List<ProductResponse> {
        requireOwnership(shopRepository.findById(shopId).orElseThrow { ShopNotFoundException(shopId) }, userId, isAdmin)
        return productRepository.findAllByShopIdOrderByIdDesc(shopId)
            .filter { it.archivedAt == null }.map(ProductMapper::toResponse)
    }

    @Transactional
    fun create(userId: Long, isAdmin: Boolean, req: CreateProductRequest): ProductResponse {
        val shop = shopRepository.findById(req.shopId).orElseThrow { ShopNotFoundException(req.shopId) }
        requireOwnership(shop, userId, isAdmin)
        val product = ShopProductEntity(
            shop = shop,
            name = req.name.trim(),
            description = req.description?.trim(),
            price = req.price,
            oldPrice = req.oldPrice,
            discountPercent = req.discountPercent,
            condition = req.condition ?: com.kazemieh.rasteh.marketplace.domain.ProductCondition.NEW,
            stock = req.stock,
            categoryName = req.categoryName?.trim(),
            emoji = req.emoji?.trim(),
            imageUrl = req.imageUrl?.trim(),
            active = true,
        )
        return ProductMapper.toResponse(productRepository.save(product))
    }

    @Transactional
    fun update(userId: Long, isAdmin: Boolean, productId: Long, req: UpdateProductRequest): ProductResponse {
        val product = productRepository.findById(productId).orElseThrow { ProductNotFoundException() }
        requireOwnership(product.shop ?: throw ProductNotFoundException(), userId, isAdmin)
        req.name?.let { product.name = it.trim() }
        req.description?.let { product.description = it.trim() }
        req.price?.let { product.price = it }
        req.oldPrice?.let { product.oldPrice = it }
        req.discountPercent?.let { product.discountPercent = it }
        req.condition?.let { product.condition = it }
        req.stock?.let { product.stock = it }
        req.categoryName?.let { product.categoryName = it.trim() }
        req.emoji?.let { product.emoji = it.trim() }
        req.imageUrl?.let { product.imageUrl = it.trim() }
        req.active?.let { product.active = it }
        return ProductMapper.toResponse(product)
    }

    @Transactional
    fun delete(userId: Long, isAdmin: Boolean, productId: Long) {
        val product = productRepository.findById(productId).orElseThrow { ProductNotFoundException() }
        requireOwnership(product.shop ?: throw ProductNotFoundException(), userId, isAdmin)
        productRepository.delete(product)
    }

    private fun requireOwnership(shop: ShopEntity, userId: Long, isAdmin: Boolean) {
        // Legacy boolean is retained only for binary compatibility; decisions are resource-aware.
        if (shop.status != ShopStatus.APPROVED) throw ShopAccessDeniedException(shop.id)
        if (!authorization.can(userId, Capability.SHOP_CATALOG_WRITE, shop.id)) throw ShopAccessDeniedException(shop.id)
    }
}
