package com.kazemieh.rasteh.marketplace.api.dto

import java.math.BigDecimal
import java.time.OffsetDateTime

data class ComparisonSpec(val key: String, val label: String, val value: String)

data class ProductResponse(
    val id: Long,
    val shopId: Long?,
    val shopName: String?,
    val shopPhone: String?,
    @get:com.fasterxml.jackson.annotation.JsonProperty("isBuyable") val isBuyable: Boolean,
    val name: String,
    val description: String?,
    val price: BigDecimal,
    val oldPrice: BigDecimal?,
    val discountPercent: Int?,
    val condition: String,
    val stock: Int,
    val categoryName: String?,
    val emoji: String?,
    val imageUrl: String?,
    val active: Boolean,
    val purchasable: Boolean,
    val createdAt: OffsetDateTime?,
    val catalogVariantId: Long? = null,
    val shopLogo: String? = null,
    val shopLocation: String? = null,
    val shopRating: Double? = null,
    val shopReviews: Int = 0,
    val hasChat: Boolean = true,
    val acceptsOffers: Boolean = true,
    val specifications: List<ComparisonSpec> = emptyList(),
    val sellerDistanceMeters: Int? = null,
)
