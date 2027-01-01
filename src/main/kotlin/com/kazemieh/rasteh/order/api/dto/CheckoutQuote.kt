package com.kazemieh.rasteh.order.api.dto

data class CheckoutLine(
    val variantId: Long,
    val quantity: Int,
    val unitPrice: Long,
    val available: Int,
)

data class CheckoutQuote(
    val lines: List<CheckoutLine>,
    val addressId: Long,
    val delivery: String,
    val paymentMode: String,
    val subtotal: Long,
    val shipping: Long,
    val total: Long,
    val wallet: Long,
    val payable: Long,
    val gatewayEnabled: Boolean,
    val discount: Long = 0,
    val pickupDestination: String? = null,
)
