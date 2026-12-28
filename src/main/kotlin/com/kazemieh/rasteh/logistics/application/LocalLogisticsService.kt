package com.kazemieh.rasteh.logistics.application

import com.kazemieh.rasteh.logistics.domain.*
import com.kazemieh.rasteh.logistics.persistence.*
import com.kazemieh.rasteh.marketplace.domain.OrderStatus
import com.kazemieh.rasteh.marketplace.order.MarketplaceOrderRepository
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

@Configuration
class CourierPartnerConfig {
    @Bean
    fun courierPartnerAdapter(): CourierPartnerAdapter = FailClosedCourierPartnerAdapter()
}

data class DeliveryQuoteResponse(
    val shopLocationId: Long,
    val mode: FulfillmentMode,
    val deliveryFeeMinorUnits: Long,
    val currency: String = "IRR",
    val sameDayAvailable: Boolean,
)

data class ShipmentCreatedResponse(
    val shipmentId: Long,
    val orderId: Long,
    val mode: FulfillmentMode,
    val status: ShipmentStatus,
    val deliveryFeeMinorUnits: Long,
    val oneTimePodCode: String,
    val partnerTrackingId: String?,
)

data class CourierWebhookResult(
    val duplicateIgnored: Boolean,
    val shipmentId: Long,
    val currentStatus: ShipmentStatus,
)

@Service
class LocalLogisticsService(
    private val zoneRepository: ShopDeliveryZoneRepository,
    private val shipmentRepository: FulfillmentShipmentRepository,
    private val webhookEventRepository: CourierWebhookEventRepository,
    private val courierPartnerAdapter: CourierPartnerAdapter,
    @Value("\${app.logistics.partner-courier-enabled:false}")
    private val partnerCourierEnabled: Boolean = false,
    @Value("\${app.logistics.webhook-secret:}")
    private val webhookSecret: String = "",
    private val clock: Clock = Clock.systemUTC(),
    private val marketplaceOrderRepository: MarketplaceOrderRepository? = null,
) {
    @Transactional
    fun createDeliveryZone(
        shopLocationId: Long,
        zoneName: String,
        maxRadiusKm: Int,
        baseFeeMinorUnits: Long,
        perKmFeeMinorUnits: Long,
        sameDayEnabled: Boolean = true,
    ): ShopDeliveryZoneEntity {
        require(zoneName.isNotBlank()) { "zoneName is required" }
        require(maxRadiusKm in 1..50) { "Local same-day radius must be 1..50 km" }
        require(baseFeeMinorUnits >= 0L && perKmFeeMinorUnits >= 0L) { "Fees must be non-negative IRR" }
        return zoneRepository.save(
            ShopDeliveryZoneEntity(
                shopLocationId = shopLocationId,
                zoneName = zoneName.trim(),
                maxRadiusKm = maxRadiusKm,
                baseFeeMinorUnits = baseFeeMinorUnits,
                perKmFeeMinorUnits = perKmFeeMinorUnits,
                sameDayEnabled = sameDayEnabled,
                active = true,
                updatedAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional(readOnly = true)
    fun quoteDeliveryFee(
        shopLocationId: Long,
        mode: FulfillmentMode,
        distanceKmRounded: Int,
    ): DeliveryQuoteResponse {
        if (mode == FulfillmentMode.SHOP_PICKUP) {
            return DeliveryQuoteResponse(shopLocationId, mode, 0L, "IRR", true)
        }
        val zone = zoneRepository.findAllByShopLocationIdAndActiveTrue(shopLocationId).firstOrNull()
            ?: throw NoSuchElementException("No active local delivery zone for shopLocationId=$shopLocationId")
        val fee = DeliveryFeeCalculator.calculateMinorUnits(
            mode = mode,
            baseFeeMinorUnits = zone.baseFeeMinorUnits,
            perKmFeeMinorUnits = zone.perKmFeeMinorUnits,
            distanceKmRounded = distanceKmRounded,
            maxRadiusKm = zone.maxRadiusKm,
        )
        return DeliveryQuoteResponse(shopLocationId, mode, fee, "IRR", zone.sameDayEnabled)
    }

    @Transactional
    fun createShipment(
        orderId: Long,
        shopLocationId: Long,
        mode: FulfillmentMode,
        distanceKmRounded: Int = 0,
        slotStart: OffsetDateTime? = null,
        slotEnd: OffsetDateTime? = null,
    ): ShipmentCreatedResponse {
        if (slotStart != null && slotEnd != null) {
            require(slotEnd.isAfter(slotStart)) { "slotEnd must be after slotStart" }
        }
        val quote = quoteDeliveryFee(shopLocationId, mode, distanceKmRounded)
        var partnerName: String? = null
        var partnerTrackingId: String? = null
        var initialStatus = ShipmentStatus.CREATED

        if (mode == FulfillmentMode.PARTNER_COURIER) {
            if (!partnerCourierEnabled || !courierPartnerAdapter.isEnabled()) {
                throw IllegalStateException("Partner courier dispatch is disabled (fail-closed).")
            }
            val dispatch = courierPartnerAdapter.requestDispatch(
                PartnerDispatchRequest(orderId, shopLocationId, quote.deliveryFeeMinorUnits),
            )
            partnerName = dispatch.partnerName
            partnerTrackingId = dispatch.trackingId
            initialStatus = ShipmentStatus.DISPATCH_REQUESTED
        }

        val rawPod = PodCodeVerifier.generateSixDigitCode()
        val now = OffsetDateTime.now(clock)
        val saved = shipmentRepository.save(
            FulfillmentShipmentEntity(
                orderId = orderId,
                shopLocationId = shopLocationId,
                mode = mode.name,
                partnerName = partnerName,
                partnerTrackingId = partnerTrackingId,
                deliveryFeeMinorUnits = quote.deliveryFeeMinorUnits,
                slotStart = slotStart,
                slotEnd = slotEnd,
                status = initialStatus.name,
                podCodeHash = PodCodeVerifier.sha256Hex(rawPod),
                podVerifiedAt = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
        return ShipmentCreatedResponse(
            shipmentId = saved.id ?: 0L,
            orderId = orderId,
            mode = mode,
            status = initialStatus,
            deliveryFeeMinorUnits = quote.deliveryFeeMinorUnits,
            oneTimePodCode = rawPod,
            partnerTrackingId = partnerTrackingId,
        )
    }

    @Transactional(readOnly = true)
    fun getShipmentShopLocationId(shipmentId: Long): Long =
        shipmentRepository.findById(shipmentId)
            .orElseThrow { NoSuchElementException("Shipment $shipmentId not found") }
            .shopLocationId

    @Transactional
    fun verifyPodAndDeliver(shipmentId: Long, rawPodCode: String): FulfillmentShipmentEntity {
        val shipment = shipmentRepository.findById(shipmentId)
            .orElseThrow { NoSuchElementException("Shipment $shipmentId not found") }
        if (shipment.podVerifiedAt != null || shipment.status == ShipmentStatus.DELIVERED.name) {
            throw IllegalStateException("POD code has already been consumed (replay blocked)")
        }
        if (!PodCodeVerifier.verify(rawPodCode, shipment.podCodeHash)) {
            throw IllegalArgumentException("Invalid POD code")
        }
        val current = ShipmentStatus.valueOf(shipment.status)
        ShipmentStateMachine.requireTransition(current, ShipmentStatus.DELIVERED)
        val now = OffsetDateTime.now(clock)
        shipment.status = ShipmentStatus.DELIVERED.name
        shipment.podVerifiedAt = now
        shipment.updatedAt = now
        val saved = shipmentRepository.save(shipment)
        // Cross-module POD → Order completion hook (only transitions READY orders cleanly)
        marketplaceOrderRepository?.findById(shipment.orderId)?.orElse(null)?.let { order ->
            if (order.status == OrderStatus.READY) {
                order.status = OrderStatus.COMPLETED
                marketplaceOrderRepository.save(order)
            }
        }
        return saved
    }

    @Transactional
    fun handlePartnerWebhook(
        partnerName: String,
        eventId: String,
        signatureHex: String,
        rawPayload: String,
        shipmentId: Long,
        reportedStatus: ShipmentStatus,
    ): CourierWebhookResult {
        if (!CourierWebhookSignatureVerifier.verify(webhookSecret, rawPayload, signatureHex)) {
            throw SecurityException("Invalid courier webhook signature")
        }
        val shipment = shipmentRepository.findById(shipmentId)
            .orElseThrow { NoSuchElementException("Shipment $shipmentId not found") }

        if (webhookEventRepository.existsByEventId(eventId)) {
            return CourierWebhookResult(
                duplicateIgnored = true,
                shipmentId = shipmentId,
                currentStatus = ShipmentStatus.valueOf(shipment.status),
            )
        }

        val current = ShipmentStatus.valueOf(shipment.status)
        ShipmentStateMachine.requireTransition(current, reportedStatus)
        val now = OffsetDateTime.now(clock)
        shipment.status = reportedStatus.name
        shipment.updatedAt = now
        shipmentRepository.save(shipment)

        webhookEventRepository.save(
            CourierWebhookEventEntity(
                partnerName = partnerName,
                eventId = eventId,
                shipmentId = shipmentId,
                statusReported = reportedStatus.name,
                receivedAt = now,
            ),
        )
        return CourierWebhookResult(
            duplicateIgnored = false,
            shipmentId = shipmentId,
            currentStatus = reportedStatus,
        )
    }

    @Transactional(readOnly = true)
    fun listByOrder(orderId: Long): List<FulfillmentShipmentEntity> =
        shipmentRepository.findAllByOrderIdOrderByCreatedAtDesc(orderId)
}
