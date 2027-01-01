package com.kazemieh.rasteh.order.api.dto

data class AddressSnapshotResponse(
    val receiverName: String,
    val receiverPhone: String,
    val country: String,
    val province: String,
    val city: String,
    val addressLine1: String,
    val addressLine2: String?,
    val postalCode: String?,
    val delivery: String? = null,
    val pickupDestination: String? = null,
)
