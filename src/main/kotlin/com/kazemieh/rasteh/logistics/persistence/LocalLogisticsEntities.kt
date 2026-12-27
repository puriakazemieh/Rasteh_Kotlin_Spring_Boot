package com.kazemieh.rasteh.logistics.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "shop_delivery_zones")
class ShopDeliveryZoneEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "zone_name", nullable = false, length = 120)
    var zoneName: String = "",

    @Column(name = "max_radius_km", nullable = false)
    var maxRadiusKm: Int = 10,

    @Column(name = "base_fee_minor_units", nullable = false)
    var baseFeeMinorUnits: Long = 0,

    @Column(name = "per_km_fee_minor_units", nullable = false)
    var perKmFeeMinorUnits: Long = 0,

    @Column(name = "same_day_enabled", nullable = false)
    var sameDayEnabled: Boolean = true,

    @Column(name = "active", nullable = false)
    var active: Boolean = true,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "fulfillment_shipments")
class FulfillmentShipmentEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "order_id", nullable = false)
    var orderId: Long = 0,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "mode", nullable = false, length = 32)
    var mode: String = "SHOP_PICKUP",

    @Column(name = "partner_name", length = 64)
    var partnerName: String? = null,

    @Column(name = "partner_tracking_id", length = 128)
    var partnerTrackingId: String? = null,

    @Column(name = "delivery_fee_minor_units", nullable = false)
    var deliveryFeeMinorUnits: Long = 0,

    @Column(name = "slot_start")
    var slotStart: OffsetDateTime? = null,

    @Column(name = "slot_end")
    var slotEnd: OffsetDateTime? = null,

    @Column(name = "status", nullable = false, length = 32)
    var status: String = "CREATED",

    @Column(name = "pod_code_hash", nullable = false, length = 128)
    var podCodeHash: String = "",

    @Column(name = "pod_verified_at")
    var podVerifiedAt: OffsetDateTime? = null,

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "courier_webhook_events")
class CourierWebhookEventEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "partner_name", nullable = false, length = 64)
    var partnerName: String = "",

    @Column(name = "event_id", nullable = false, unique = true, length = 128)
    var eventId: String = "",

    @Column(name = "shipment_id", nullable = false)
    var shipmentId: Long = 0,

    @Column(name = "status_reported", nullable = false, length = 32)
    var statusReported: String = "",

    @Column(name = "received_at", nullable = false)
    var receivedAt: OffsetDateTime = OffsetDateTime.now(),
)

interface ShopDeliveryZoneRepository : JpaRepository<ShopDeliveryZoneEntity, Long> {
    fun findAllByShopLocationIdAndActiveTrue(shopLocationId: Long): List<ShopDeliveryZoneEntity>
}

interface FulfillmentShipmentRepository : JpaRepository<FulfillmentShipmentEntity, Long> {
    fun findAllByOrderIdOrderByCreatedAtDesc(orderId: Long): List<FulfillmentShipmentEntity>
}

interface CourierWebhookEventRepository : JpaRepository<CourierWebhookEventEntity, Long> {
    fun existsByEventId(eventId: String): Boolean
}
