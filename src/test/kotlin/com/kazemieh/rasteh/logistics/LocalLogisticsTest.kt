package com.kazemieh.rasteh.logistics

import com.kazemieh.rasteh.logistics.application.LocalLogisticsService
import com.kazemieh.rasteh.logistics.domain.*
import com.kazemieh.rasteh.logistics.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Optional

class LocalLogisticsTest {

    @Test
    fun `delivery fee calculator uses exact Long IRR and enforces local radius`() {
        assertEquals(0L, DeliveryFeeCalculator.calculateMinorUnits(FulfillmentMode.SHOP_PICKUP, 500_000L, 50_000L, 5, 10))
        assertEquals(750_000L, DeliveryFeeCalculator.calculateMinorUnits(FulfillmentMode.MERCHANT_COURIER, 500_000L, 50_000L, 5, 10))
        assertThrows(IllegalArgumentException::class.java) {
            DeliveryFeeCalculator.calculateMinorUnits(FulfillmentMode.MERCHANT_COURIER, 500_000L, 50_000L, 25, 10)
        }
    }

    @Test
    fun `POD verification succeeds once and blocks replay`() {
        val shipmentRepo = mockk<FulfillmentShipmentRepository>()
        val rawCode = "482910"
        val shipment = FulfillmentShipmentEntity(
            id = 55L,
            orderId = 10L,
            shopLocationId = 3L,
            mode = FulfillmentMode.MERCHANT_COURIER.name,
            status = ShipmentStatus.IN_TRANSIT.name,
            podCodeHash = PodCodeVerifier.sha256Hex(rawCode),
        )
        every { shipmentRepo.findById(55L) } returns Optional.of(shipment)
        every { shipmentRepo.save(any()) } answers { firstArg() }

        val service = LocalLogisticsService(
            zoneRepository = mockk(relaxed = true),
            shipmentRepository = shipmentRepo,
            webhookEventRepository = mockk(relaxed = true),
            courierPartnerAdapter = FailClosedCourierPartnerAdapter(),
        )

        val delivered = service.verifyPodAndDeliver(55L, rawCode)
        assertEquals(ShipmentStatus.DELIVERED.name, delivered.status)
        assertNotNull(delivered.podVerifiedAt)

        // Second attempt must be blocked (no replay)
        assertThrows(IllegalStateException::class.java) {
            service.verifyPodAndDeliver(55L, rawCode)
        }
    }

    @Test
    fun `partner courier is fail-closed by default and webhook validates signature and idempotency`() {
        val zoneRepo = mockk<ShopDeliveryZoneRepository>()
        val shipmentRepo = mockk<FulfillmentShipmentRepository>()
        val webhookRepo = mockk<CourierWebhookEventRepository>()
        every { zoneRepo.findAllByShopLocationIdAndActiveTrue(3L) } returns listOf(
            ShopDeliveryZoneEntity(id = 1L, shopLocationId = 3L, zoneName = "مرکز", maxRadiusKm = 10, baseFeeMinorUnits = 400_000L),
        )

        val secret = "test-courier-secret"
        val service = LocalLogisticsService(
            zoneRepository = zoneRepo,
            shipmentRepository = shipmentRepo,
            webhookEventRepository = webhookRepo,
            courierPartnerAdapter = FailClosedCourierPartnerAdapter(),
            partnerCourierEnabled = false,
            webhookSecret = secret,
        )

        assertThrows(IllegalStateException::class.java) {
            service.createShipment(10L, 3L, FulfillmentMode.PARTNER_COURIER, 3)
        }

        val shipment = FulfillmentShipmentEntity(
            id = 77L,
            orderId = 10L,
            shopLocationId = 3L,
            mode = FulfillmentMode.PARTNER_COURIER.name,
            status = ShipmentStatus.DISPATCH_REQUESTED.name,
            podCodeHash = PodCodeVerifier.sha256Hex("123456"),
        )
        every { shipmentRepo.findById(77L) } returns Optional.of(shipment)
        every { shipmentRepo.save(any()) } answers { firstArg() }
        every { webhookRepo.save(any()) } answers { firstArg() }

        val payload = "evt-1:77:PICKED_UP"
        val validSig = CourierWebhookSignatureVerifier.signHex(secret, payload)

        // Invalid signature rejected
        assertThrows(SecurityException::class.java) {
            service.handlePartnerWebhook("snappbox", "evt-1", "bad-sig", payload, 77L, ShipmentStatus.PICKED_UP)
        }

        // First valid delivery processes transition
        every { webhookRepo.existsByEventId("evt-1") } returns false
        val first = service.handlePartnerWebhook("snappbox", "evt-1", validSig, payload, 77L, ShipmentStatus.PICKED_UP)
        assertFalse(first.duplicateIgnored)
        assertEquals(ShipmentStatus.PICKED_UP, first.currentStatus)

        // Duplicate eventId is idempotently ignored
        every { webhookRepo.existsByEventId("evt-1") } returns true
        val second = service.handlePartnerWebhook("snappbox", "evt-1", validSig, payload, 77L, ShipmentStatus.PICKED_UP)
        assertTrue(second.duplicateIgnored)
        assertEquals(ShipmentStatus.PICKED_UP, second.currentStatus)
    }
}
