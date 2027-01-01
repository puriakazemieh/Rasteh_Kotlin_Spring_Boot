package com.kazemieh.rasteh.marketplace.application

import com.kazemieh.rasteh.ecosystem.persistence.SponsoredPlacementRepository
import com.kazemieh.rasteh.marketplace.api.dto.ProductResponse
import com.kazemieh.rasteh.marketplace.api.dto.ShopResponse
import com.kazemieh.rasteh.marketplace.api.mapper.ProductMapper
import com.kazemieh.rasteh.marketplace.api.mapper.ShopMapper
import com.kazemieh.rasteh.marketplace.domain.ProductCondition
import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.domain.ShopType
import com.kazemieh.rasteh.marketplace.persistence.ShopProductRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopProductEntity
import com.kazemieh.rasteh.scorecard.domain.SellerTier
import com.kazemieh.rasteh.scorecard.persistence.SellerHealthSnapshotRepository
import jakarta.persistence.criteria.Predicate
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.OffsetDateTime

/**
 * جست‌وجویِ فروشگاه/کالا با فیلترهایِ v2 (راسته، محل، دسته، وضعیت، قیمت، مرتب‌سازی).
 * صفحهٔ search. همیشه فقط موجودیت‌هایِ در دسترس (فروشگاهِ APPROVED، کالایِ active).
 */
@Service
class SearchService(
    private val shopRepository: ShopRepository,
    private val productRepository: ShopProductRepository,
    private val sellerHealthSnapshotRepository: SellerHealthSnapshotRepository? = null,
    private val sponsoredPlacementRepository: SponsoredPlacementRepository? = null,
    private val jdbc: org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate? = null,
) {

    @Transactional(readOnly = true)
    fun searchShops(
        query: String?,
        rastehId: Long?,
        locationId: Long?,
        type: String?,
        sort: String?,
    ): List<ShopResponse> {
        val spec = Specification<ShopEntity> { root, _, cb ->
            val predicates = mutableListOf<Predicate>()
            predicates += cb.equal(root.get<ShopStatus>("status"), ShopStatus.APPROVED)
            if (!query.isNullOrBlank()) {
                predicates += cb.like(cb.lower(root.get("name")), "%${query.trim().lowercase()}%")
            }
            rastehId?.let { predicates += cb.equal(root.get<ShopEntity>("rasteh").get<Long>("id"), it) }
            locationId?.let { predicates += cb.equal(root.get<ShopEntity>("location").get<Long>("id"), it) }
            type?.let { runCatching { ShopType.valueOf(it) }.getOrNull()?.let { t -> predicates += cb.equal(root.get<ShopType>("type"), t) } }
            cb.and(*predicates.toTypedArray())
        }
        val sortSpec = when (sort) {
            "sales" -> Sort.by(Sort.Direction.DESC, "salesCount")
            "newest" -> Sort.by(Sort.Direction.DESC, "id")
            else -> Sort.by(Sort.Direction.DESC, "rating")
        }
        val base = shopRepository.findAll(spec, sortSpec)
        val ranked = if (sort.isNullOrBlank() || sort == "rating") {
            val healthMap = loadHealthBoostMap(base.map { it.id })
            base.sortedWith(compareByDescending<ShopEntity> { healthMap[it.id] ?: 0.0 }.thenByDescending { it.rating })
        } else {
            base
        }
        return ranked.map(ShopMapper::toResponse)
    }

    @Transactional(readOnly = true)
    fun searchProducts(
        query: String?,
        shopId: Long?,
        locationId: Long?,
        condition: String?,
        minPrice: Long?,
        maxPrice: Long?,
        sort: String?,
        cityId: Long? = null,
        categoryId: Long? = null,
        freshOnly: Boolean = false,
        neighborhoodIds: List<java.util.UUID> = emptyList(),
    ): List<ProductResponse> {
        if (neighborhoodIds.size > 20) throw com.kazemieh.rasteh.shared.error.BadRequestException(
            "Too many neighborhoods", "MARKET_REFERENCE_INVALID",
        )
        val clusters = if (neighborhoodIds.isEmpty()) emptyList() else jdbc?.queryForList(
            "select id from geo_clusters where neighborhood_id in (:ids)", mapOf("ids" to neighborhoodIds), java.util.UUID::class.java,
        ).orEmpty()
        if (neighborhoodIds.isNotEmpty() && clusters.isEmpty()) return emptyList()
        val spec = Specification<ShopProductEntity> { root, criteria, cb ->
            val predicates = mutableListOf<Predicate>()
            predicates += cb.isTrue(root.get("active"))
            predicates += cb.equal(root.get<ShopEntity>("shop").get<ShopStatus>("status"), ShopStatus.APPROVED)
            if (!query.isNullOrBlank()) {
                predicates += cb.like(cb.lower(root.get("name")), "%${query.trim().lowercase()}%")
            }
            shopId?.let { predicates += cb.equal(root.get<ShopEntity>("shop").get<Long>("id"), it) }
            locationId?.let { predicates += cb.equal(root.get<ShopEntity>("shop").get<Any>("location").get<Long>("id"), it) }
            cityId?.let { predicates += cb.equal(root.get<ShopEntity>("shop").get<Any>("location").get<Any>("city").get<Long>("id"), it) }
            categoryId?.let { predicates += cb.equal(root.get<ShopEntity>("shop").get<Any>("rasteh").get<Long>("id"), it) }
            if (clusters.isNotEmpty() && criteria != null) {
                val matched = criteria.subquery(Long::class.javaObjectType)
                val seller = matched.from(com.kazemieh.rasteh.canonical.persistence.entity.ShopLocationEntity::class.java)
                matched.select(seller.get("externalShopId")).where(
                    cb.equal(seller.get<Long>("externalShopId"), root.get<ShopEntity>("shop").get<Long>("id")),
                    seller.get<java.util.UUID>("clusterId").`in`(clusters),
                )
                predicates += cb.exists(matched)
            }
            if (freshOnly && criteria != null) {
                val matches = criteria.subquery(Long::class.javaObjectType)
                val offer = matches.from(com.kazemieh.rasteh.canonical.persistence.entity.ShopOfferEntity::class.java)
                matches.select(offer.get("externalShopProductId")).where(
                    cb.equal(offer.get<Long>("externalShopProductId"), root.get<Long>("id")),
                    cb.isTrue(offer.get("active")),
                    cb.isFalse(offer.get("stale")),
                )
                predicates += cb.exists(matches)
            }
            condition?.let {
                runCatching { ProductCondition.valueOf(it) }.getOrNull()?.let { c ->
                    predicates += cb.equal(root.get<ProductCondition>("condition"), c)
                }
            }
            minPrice?.let { predicates += cb.greaterThanOrEqualTo(root.get("price"), BigDecimal.valueOf(it)) }
            maxPrice?.let { predicates += cb.lessThanOrEqualTo(root.get("price"), BigDecimal.valueOf(it)) }
            cb.and(*predicates.toTypedArray())
        }
        val sortSpec = when (sort) {
            "cheapest" -> Sort.by(Sort.Direction.ASC, "price")
            "expensive" -> Sort.by(Sort.Direction.DESC, "price")
            else -> Sort.by(Sort.Direction.DESC, "id")
        }
        val base = productRepository.findAll(spec, sortSpec)
        val ranked = if (sort.isNullOrBlank() || sort == "relevance") {
            val now = OffsetDateTime.now()
            val sponsoredOfferIds = sponsoredPlacementRepository
                ?.findAllByActiveTrueAndStartsAtLessThanEqualAndEndsAtGreaterThanEqual(now, now)
                ?.map { it.offerId }
                ?.toSet()
                .orEmpty()
            val healthMap = loadHealthBoostMap(base.mapNotNull { it.shop?.id }.distinct())
            // Enforce a strict 20% sponsored cap at the top and boost organic items by seller health tier
            val (sponsored, organic) = base.partition { it.id in sponsoredOfferIds }
            val sponsoredCap = (base.size / 5).coerceAtLeast(if (organic.isEmpty()) sponsored.size else 0)
            val orderedOrganic = organic.sortedWith(
                compareByDescending<ShopProductEntity> { healthMap[it.shop?.id] ?: 0.0 }.thenByDescending { it.id },
            )
            val orderedSponsored = sponsored.take(sponsoredCap)
            val overflowSponsored = sponsored.drop(sponsoredCap)
            orderedSponsored + orderedOrganic + overflowSponsored
        } else {
            base
        }
        return ranked.map(ProductMapper::toResponse)
    }

    private fun loadHealthBoostMap(shopIds: List<Long>): Map<Long, Double> {
        val repo = sellerHealthSnapshotRepository ?: return emptyMap()
        if (shopIds.isEmpty()) return emptyMap()
        return runCatching {
            repo.findAllById(shopIds).associate { snap ->
                val boost = when (runCatching { SellerTier.valueOf(snap.tier) }.getOrNull()) {
                    SellerTier.TOP_LOCAL -> 15.0
                    SellerTier.TRUSTED -> 8.0
                    SellerTier.STANDARD -> 0.0
                    null -> 0.0
                }
                snap.shopLocationId to boost
            }
        }.getOrDefault(emptyMap())
    }
}
