package com.kazemieh.rasteh.wholesale.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "wholesale_price_tiers")
class WholesalePriceTierEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "offer_id", nullable = false) var offerId: Long = 0,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "min_quantity", nullable = false) var minQuantity: Int = 2,
    @Column(name = "unit_price_minor_units", nullable = false) var unitPriceMinorUnits: Long = 0,
)

@Entity
@Table(name = "b2b_proforma_invoices")
class B2bProformaInvoiceEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "invoice_number", nullable = false, unique = true, length = 64) var invoiceNumber: String = "",
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "buyer_user_id", nullable = false) var buyerUserId: Long = 0,
    @Column(name = "buyer_business_name", nullable = false, length = 200) var buyerBusinessName: String = "",
    @Column(name = "lines_json", nullable = false, columnDefinition = "TEXT") var linesJson: String = "[]",
    @Column(name = "subtotal_minor_units", nullable = false) var subtotalMinorUnits: Long = 0,
    @Column(name = "tax_minor_units", nullable = false) var taxMinorUnits: Long = 0,
    @Column(name = "total_minor_units", nullable = false) var totalMinorUnits: Long = 0,
    @Column(name = "status", nullable = false, length = 24) var status: String = "ISSUED",
    @Column(name = "valid_until", nullable = false) var validUntil: OffsetDateTime = OffsetDateTime.now(),
    @Column(name = "created_at", nullable = false) var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

interface WholesalePriceTierRepository : JpaRepository<WholesalePriceTierEntity, Long> {
    fun findAllByOfferIdOrderByMinQuantityAsc(offerId: Long): List<WholesalePriceTierEntity>
}

interface B2bProformaInvoiceRepository : JpaRepository<B2bProformaInvoiceEntity, Long> {
    fun findAllByBuyerUserIdOrderByCreatedAtDesc(buyerUserId: Long): List<B2bProformaInvoiceEntity>
}
