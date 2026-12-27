package com.kazemieh.rasteh.commerce.persistence

import com.kazemieh.rasteh.commerce.domain.CommerceOrderStatus
import com.kazemieh.rasteh.commerce.domain.LedgerEntryType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "commerce_orders")
class CommerceOrderEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) var userId: Long = 0,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: UUID = UUID.randomUUID(),
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) var status: CommerceOrderStatus = CommerceOrderStatus.PLACED,
    @Column(nullable = false, length = 3) var currency: String = "IRR",
    @Column(name = "payable_total_minor_units", nullable = false) var payableTotalMinorUnits: Long = 0,
    @Column(name = "wallet_paid_minor_units", nullable = false) var walletPaidMinorUnits: Long = 0,
    @Column(name = "gateway_paid_minor_units", nullable = false) var gatewayPaidMinorUnits: Long = 0,
    @Column(name = "pickup_code_hash", length = 64) var pickupCodeHash: String? = null,
    @Column(name = "pickup_code_used_at") var pickupCodeUsedAt: OffsetDateTime? = null,
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 120) var idempotencyKey: String = "",
    @Version @Column(nullable = false) var version: Long = 0,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "commerce_order_lines")
class CommerceOrderLineEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "order_id", nullable = false) var orderId: UUID = UUID.randomUUID(),
    @Column(name = "offer_id", nullable = false) var offerId: UUID = UUID.randomUUID(),
    @Column(name = "product_title_snapshot", nullable = false) var productTitleSnapshot: String = "",
    @Column(name = "unit_price_minor_units", nullable = false) var unitPriceMinorUnits: Long = 0,
    @Column(nullable = false) var quantity: Int = 1,
    @Column(name = "line_total_minor_units", nullable = false) var lineTotalMinorUnits: Long = 0,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "commerce_ledger_entries")
class CommerceLedgerEntryEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "order_id", nullable = false) var orderId: UUID = UUID.randomUUID(),
    @Enumerated(EnumType.STRING) @Column(name = "entry_type", nullable = false, length = 16) var entryType: LedgerEntryType = LedgerEntryType.CHARGE,
    @Column(name = "amount_minor_units", nullable = false) var amountMinorUnits: Long = 0,
    @Column(nullable = false, length = 3) var currency: String = "IRR",
    @Column(name = "business_ref", nullable = false, length = 120) var businessRef: String = "",
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 120) var idempotencyKey: String = "",
    @Column(name = "actor_user_id") var actorUserId: Long? = null,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "commerce_reconciliation_runs")
class CommerceReconciliationRunEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "checked_orders", nullable = false) var checkedOrders: Int = 0,
    @Column(name = "mismatched_orders", nullable = false) var mismatchedOrders: Int = 0,
    @Column(nullable = false, length = 24) var status: String = "OK",
    @Column(name = "summary_json", columnDefinition = "jsonb") var summaryJson: String = "{}",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

interface CommerceOrderRepository : JpaRepository<CommerceOrderEntity, UUID> {
    fun findByIdempotencyKey(key: String): CommerceOrderEntity?
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<CommerceOrderEntity>
}

interface CommerceOrderLineRepository : JpaRepository<CommerceOrderLineEntity, UUID> {
    fun findAllByOrderId(orderId: UUID): List<CommerceOrderLineEntity>
}

interface CommerceLedgerEntryRepository : JpaRepository<CommerceLedgerEntryEntity, UUID> {
    fun findByIdempotencyKey(key: String): CommerceLedgerEntryEntity?
    fun findAllByOrderIdOrderByCreatedAtAsc(orderId: UUID): List<CommerceLedgerEntryEntity>
}

interface CommerceReconciliationRunRepository : JpaRepository<CommerceReconciliationRunEntity, UUID>
