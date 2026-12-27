package com.kazemieh.rasteh.commerce.domain

import com.kazemieh.rasteh.canonical.domain.SaleMode
import java.util.UUID

enum class CommerceOrderStatus {
    PLACED,
    PAYMENT_PENDING,
    PAID,
    CONFIRMED,
    READY_FOR_PICKUP,
    COMPLETED,
    FAILED,
    EXPIRED,
    CANCEL_REQUESTED,
    CANCELLED,
    REFUND_PENDING,
    REFUNDED,
    MANUAL_REVIEW,
}

enum class LedgerEntryType { CHARGE, REFUND, ADJUSTMENT, REVERSAL }

object CommerceStateMachine {
    private val transitions: Map<CommerceOrderStatus, Set<CommerceOrderStatus>> = mapOf(
        CommerceOrderStatus.PLACED to setOf(
            CommerceOrderStatus.PAYMENT_PENDING,
            CommerceOrderStatus.CANCELLED,
            CommerceOrderStatus.EXPIRED,
        ),
        CommerceOrderStatus.PAYMENT_PENDING to setOf(
            CommerceOrderStatus.PAID,
            CommerceOrderStatus.FAILED,
            CommerceOrderStatus.EXPIRED,
            CommerceOrderStatus.MANUAL_REVIEW,
        ),
        CommerceOrderStatus.PAID to setOf(
            CommerceOrderStatus.CONFIRMED,
            CommerceOrderStatus.CANCEL_REQUESTED,
            CommerceOrderStatus.MANUAL_REVIEW,
        ),
        CommerceOrderStatus.CONFIRMED to setOf(
            CommerceOrderStatus.READY_FOR_PICKUP,
            CommerceOrderStatus.CANCEL_REQUESTED,
        ),
        CommerceOrderStatus.READY_FOR_PICKUP to setOf(
            CommerceOrderStatus.COMPLETED,
            CommerceOrderStatus.CANCEL_REQUESTED,
        ),
        CommerceOrderStatus.CANCEL_REQUESTED to setOf(
            CommerceOrderStatus.CANCELLED,
            CommerceOrderStatus.MANUAL_REVIEW,
        ),
        CommerceOrderStatus.CANCELLED to setOf(
            CommerceOrderStatus.REFUND_PENDING,
        ),
        CommerceOrderStatus.REFUND_PENDING to setOf(
            CommerceOrderStatus.REFUNDED,
            CommerceOrderStatus.MANUAL_REVIEW,
        ),
        CommerceOrderStatus.COMPLETED to emptySet(),
        CommerceOrderStatus.FAILED to emptySet(),
        CommerceOrderStatus.EXPIRED to emptySet(),
        CommerceOrderStatus.REFUNDED to emptySet(),
        CommerceOrderStatus.MANUAL_REVIEW to setOf(
            CommerceOrderStatus.PAID,
            CommerceOrderStatus.CANCELLED,
            CommerceOrderStatus.REFUNDED,
        ),
    )

    fun canTransition(from: CommerceOrderStatus, to: CommerceOrderStatus): Boolean =
        transitions[from]?.contains(to) == true

    fun requireTransition(from: CommerceOrderStatus, to: CommerceOrderStatus) {
        require(canTransition(from, to)) { "Invalid order transition from $from to $to" }
    }
}

data class CartOfferLine(
    val offerId: UUID,
    val shopLocationId: UUID,
    val title: String,
    val saleMode: SaleMode,
    val active: Boolean,
    val stale: Boolean,
    val unitPriceMinorUnits: Long?,
    val availableQuantity: Int,
    val quantity: Int,
)

data class PricedLineSnapshot(
    val offerId: UUID,
    val title: String,
    val unitPriceMinorUnits: Long,
    val quantity: Int,
    val lineTotalMinorUnits: Long,
)

data class PricingBreakdown(
    val shopLocationId: UUID,
    val lines: List<PricedLineSnapshot>,
    val payableTotalMinorUnits: Long,
    val walletPaidMinorUnits: Long,
    val gatewayPaidMinorUnits: Long,
)

/**
 * Exact integer IRR pricing and single-shop cart validator.
 * Floating-point types (Float/Double) are strictly forbidden.
 */
object ExactPricingCalculator {
    fun priceSingleShopCart(
        items: List<CartOfferLine>,
        walletPaidMinorUnits: Long = 0L,
    ): PricingBreakdown {
        require(items.isNotEmpty()) { "Cart must contain at least one item" }
        require(walletPaidMinorUnits >= 0L) { "walletPaidMinorUnits must not be negative" }

        val shopIds = items.map { it.shopLocationId }.distinct()
        require(shopIds.size == 1) { "Multi-shop carts are not permitted; all items must belong to one shop" }

        val snapshots = items.map { item ->
            require(item.active) { "Offer ${item.offerId} is inactive" }
            require(!item.stale) { "Offer ${item.offerId} is stale and requires fresh confirmation" }
            require(item.saleMode == SaleMode.BUYABLE) { "Offer ${item.offerId} is not BUYABLE" }
            val unitPrice = item.unitPriceMinorUnits
                ?: throw IllegalArgumentException("BUYABLE offer ${item.offerId} must have an exact price")
            require(unitPrice >= 0L) { "Offer price must not be negative" }
            require(item.quantity > 0) { "Quantity must be positive" }
            require(item.quantity <= item.availableQuantity) { "Insufficient inventory for offer ${item.offerId}" }

            val lineTotal = Math.multiplyExact(unitPrice, item.quantity.toLong())
            PricedLineSnapshot(
                offerId = item.offerId,
                title = item.title,
                unitPriceMinorUnits = unitPrice,
                quantity = item.quantity,
                lineTotalMinorUnits = lineTotal,
            )
        }

        val payableTotal = snapshots.fold(0L) { acc, line -> Math.addExact(acc, line.lineTotalMinorUnits) }
        require(walletPaidMinorUnits <= payableTotal) { "walletPaidMinorUnits cannot exceed payableTotalMinorUnits" }
        val gatewayPaid = payableTotal - walletPaidMinorUnits

        return PricingBreakdown(
            shopLocationId = shopIds.first(),
            lines = snapshots,
            payableTotalMinorUnits = payableTotal,
            walletPaidMinorUnits = walletPaidMinorUnits,
            gatewayPaidMinorUnits = gatewayPaid,
        )
    }
}

data class LedgerEntryAmount(val type: LedgerEntryType, val amountMinorUnits: Long)

object CommerceReconciliationEvaluator {
    fun netChargedMinorUnits(entries: List<LedgerEntryAmount>): Long =
        entries.fold(0L) { acc, entry ->
            when (entry.type) {
                LedgerEntryType.CHARGE, LedgerEntryType.ADJUSTMENT -> Math.addExact(acc, entry.amountMinorUnits)
                LedgerEntryType.REFUND, LedgerEntryType.REVERSAL -> Math.subtractExact(acc, entry.amountMinorUnits)
            }
        }

    fun isBalanced(
        status: CommerceOrderStatus,
        payableTotalMinorUnits: Long,
        entries: List<LedgerEntryAmount>,
    ): Boolean {
        val net = netChargedMinorUnits(entries)
        return when (status) {
            CommerceOrderStatus.PAID,
            CommerceOrderStatus.CONFIRMED,
            CommerceOrderStatus.READY_FOR_PICKUP,
            CommerceOrderStatus.COMPLETED -> net == payableTotalMinorUnits
            CommerceOrderStatus.REFUNDED -> net == 0L
            else -> true
        }
    }
}
