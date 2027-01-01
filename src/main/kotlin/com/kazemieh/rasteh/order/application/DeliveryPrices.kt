package com.kazemieh.rasteh.order.application

import com.kazemieh.rasteh.shared.error.BadRequestException
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

@Component
class DeliveryPrices(
    @Value("\${app.checkout.standard-irr:0}") private val standardIrr: Long,
    @Value("\${app.checkout.courier-toman:-1}") private val courierToman: Long,
    @Value("\${app.checkout.cart-pickup-address:}") private val pickupAddress: String = "",
) {
    init {
        require(standardIrr in 0..9_999_999_999)
        require(courierToman in -1..9_999_999_999)
    }

    fun cart(delivery: String): Long = when (delivery) {
        "STANDARD" -> standardIrr
        "PICKUP" -> if (pickupDestination() != null) 0 else reject()
        "COURIER" -> Math.multiplyExact(courier(), 10L)
        else -> reject()
    }

    fun credit(delivery: String): Long = when (delivery) {
        "PICKUP" -> 0
        "COURIER" -> courier()
        else -> reject()
    }

    fun pickupDestination(): String? = pickupAddress.trim().ifBlank { null }

    private fun courier() = courierToman.takeIf { it >= 0 } ?: reject()
    private fun reject(): Nothing = throw BadRequestException("Delivery method unavailable", "DELIVERY_UNAVAILABLE")
}
