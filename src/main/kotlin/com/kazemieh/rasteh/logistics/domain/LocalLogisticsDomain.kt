package com.kazemieh.rasteh.logistics.domain

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class FulfillmentMode {
    SHOP_PICKUP,
    MERCHANT_COURIER,
    PARTNER_COURIER,
}

enum class ShipmentStatus {
    CREATED,
    DISPATCH_REQUESTED,
    PICKED_UP,
    IN_TRANSIT,
    DELIVERED,
    FAILED,
    RETURNED,
}

object ShipmentStateMachine {
    private val transitions: Map<ShipmentStatus, Set<ShipmentStatus>> = mapOf(
        ShipmentStatus.CREATED to setOf(ShipmentStatus.DISPATCH_REQUESTED, ShipmentStatus.DELIVERED, ShipmentStatus.FAILED),
        ShipmentStatus.DISPATCH_REQUESTED to setOf(ShipmentStatus.PICKED_UP, ShipmentStatus.FAILED),
        ShipmentStatus.PICKED_UP to setOf(ShipmentStatus.IN_TRANSIT, ShipmentStatus.DELIVERED, ShipmentStatus.FAILED, ShipmentStatus.RETURNED),
        ShipmentStatus.IN_TRANSIT to setOf(ShipmentStatus.DELIVERED, ShipmentStatus.FAILED, ShipmentStatus.RETURNED),
        ShipmentStatus.DELIVERED to emptySet(),
        ShipmentStatus.FAILED to setOf(ShipmentStatus.RETURNED),
        ShipmentStatus.RETURNED to emptySet(),
    )

    fun canTransition(from: ShipmentStatus, to: ShipmentStatus): Boolean =
        transitions[from]?.contains(to) == true

    fun requireTransition(from: ShipmentStatus, to: ShipmentStatus) {
        require(canTransition(from, to)) {
            "Invalid shipment transition from $from to $to"
        }
    }
}

/**
 * Exact integer IRR minor-unit delivery fee calculator (zero floating-point money).
 */
object DeliveryFeeCalculator {
    fun calculateMinorUnits(
        mode: FulfillmentMode,
        baseFeeMinorUnits: Long,
        perKmFeeMinorUnits: Long,
        distanceKmRounded: Int,
        maxRadiusKm: Int,
    ): Long {
        if (mode == FulfillmentMode.SHOP_PICKUP) return 0L
        require(baseFeeMinorUnits >= 0L) { "baseFeeMinorUnits must be non-negative" }
        require(perKmFeeMinorUnits >= 0L) { "perKmFeeMinorUnits must be non-negative" }
        require(distanceKmRounded >= 0) { "distanceKmRounded must be non-negative" }
        require(distanceKmRounded <= maxRadiusKm) {
            "Requested local delivery distance ($distanceKmRounded km) exceeds local same-day radius ($maxRadiusKm km)"
        }
        return Math.addExact(baseFeeMinorUnits, Math.multiplyExact(perKmFeeMinorUnits, distanceKmRounded.toLong()))
    }
}

object PodCodeVerifier {
    private val random = SecureRandom()

    fun generateSixDigitCode(): String = "%06d".format(random.nextInt(1_000_000))

    fun sha256Hex(rawCode: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawCode.trim().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verify(rawCode: String, storedHash: String): Boolean {
        if (rawCode.isBlank() || storedHash.isBlank()) return false
        return MessageDigest.isEqual(
            sha256Hex(rawCode).toByteArray(Charsets.UTF_8),
            storedHash.toByteArray(Charsets.UTF_8),
        )
    }
}

object CourierWebhookSignatureVerifier {
    fun signHex(secret: String, payload: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(payload.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun verify(secret: String, payload: String, providedSignatureHex: String): Boolean {
        if (secret.isBlank() || providedSignatureHex.isBlank()) return false
        val expected = signHex(secret, payload).toByteArray(Charsets.UTF_8)
        val provided = providedSignatureHex.trim().lowercase().toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(expected, provided)
    }
}

data class PartnerDispatchRequest(
    val orderId: Long,
    val shopLocationId: Long,
    val deliveryFeeMinorUnits: Long,
)

data class PartnerDispatchResponse(
    val partnerName: String,
    val trackingId: String,
)

interface CourierPartnerAdapter {
    fun isEnabled(): Boolean
    fun requestDispatch(request: PartnerDispatchRequest): PartnerDispatchResponse
}

class FailClosedCourierPartnerAdapter : CourierPartnerAdapter {
    override fun isEnabled(): Boolean = false

    override fun requestDispatch(request: PartnerDispatchRequest): PartnerDispatchResponse {
        throw IllegalStateException("Partner courier dispatch is disabled (fail-closed) until a courier partner is configured.")
    }
}
