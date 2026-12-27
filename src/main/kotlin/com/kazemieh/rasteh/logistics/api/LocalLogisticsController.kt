package com.kazemieh.rasteh.logistics.api

import com.kazemieh.rasteh.logistics.application.*
import com.kazemieh.rasteh.logistics.domain.FulfillmentMode
import com.kazemieh.rasteh.logistics.domain.ShipmentStatus
import com.kazemieh.rasteh.logistics.persistence.FulfillmentShipmentEntity
import com.kazemieh.rasteh.logistics.persistence.ShopDeliveryZoneEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime

data class CreateDeliveryZoneRequest(
    val zoneName: String,
    val maxRadiusKm: Int = 10,
    val baseFeeMinorUnits: Long = 0,
    val perKmFeeMinorUnits: Long = 0,
    val sameDayEnabled: Boolean = true,
)

data class CreateShipmentRequest(
    val orderId: Long,
    val shopLocationId: Long,
    val mode: FulfillmentMode = FulfillmentMode.SHOP_PICKUP,
    val distanceKmRounded: Int = 0,
    val slotStart: OffsetDateTime? = null,
    val slotEnd: OffsetDateTime? = null,
)

data class VerifyPodRequest(
    val podCode: String,
)

data class CourierWebhookPayload(
    val eventId: String,
    val shipmentId: Long,
    val status: ShipmentStatus,
)

@RestController
@RequestMapping("/api/v1")
class LocalLogisticsController(
    private val service: LocalLogisticsService,
) {
    @PostMapping("/shops/{shopLocationId}/delivery-zones")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun createZone(
        @PathVariable shopLocationId: Long,
        @RequestBody req: CreateDeliveryZoneRequest,
    ): ShopDeliveryZoneEntity =
        service.createDeliveryZone(
            shopLocationId = shopLocationId,
            zoneName = req.zoneName,
            maxRadiusKm = req.maxRadiusKm,
            baseFeeMinorUnits = req.baseFeeMinorUnits,
            perKmFeeMinorUnits = req.perKmFeeMinorUnits,
            sameDayEnabled = req.sameDayEnabled,
        )

    @GetMapping("/shops/{shopLocationId}/delivery-quote")
    fun quoteDelivery(
        @PathVariable shopLocationId: Long,
        @RequestParam(defaultValue = "SHOP_PICKUP") mode: FulfillmentMode,
        @RequestParam(defaultValue = "0") distanceKm: Int,
    ): DeliveryQuoteResponse =
        service.quoteDeliveryFee(shopLocationId, mode, distanceKm)

    @PostMapping("/shipments")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun createShipment(@RequestBody req: CreateShipmentRequest): ShipmentCreatedResponse =
        service.createShipment(
            orderId = req.orderId,
            shopLocationId = req.shopLocationId,
            mode = req.mode,
            distanceKmRounded = req.distanceKmRounded,
            slotStart = req.slotStart,
            slotEnd = req.slotEnd,
        )

    @PostMapping("/shipments/{id}/verify-pod")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun verifyPod(
        @PathVariable id: Long,
        @RequestBody req: VerifyPodRequest,
    ): FulfillmentShipmentEntity =
        service.verifyPodAndDeliver(id, req.podCode)

    @GetMapping("/shipments/order/{orderId}")
    fun listByOrder(@PathVariable orderId: Long): List<FulfillmentShipmentEntity> =
        service.listByOrder(orderId)

    @PostMapping("/webhooks/courier/{partnerName}")
    fun handleWebhook(
        @PathVariable partnerName: String,
        @RequestHeader("X-Courier-Signature") signature: String,
        @RequestBody payload: CourierWebhookPayload,
    ): CourierWebhookResult {
        val canonicalPayload = "${payload.eventId}:${payload.shipmentId}:${payload.status.name}"
        return service.handlePartnerWebhook(
            partnerName = partnerName,
            eventId = payload.eventId,
            signatureHex = signature,
            rawPayload = canonicalPayload,
            shipmentId = payload.shipmentId,
            reportedStatus = payload.status,
        )
    }
}
