package com.kazemieh.rasteh.commerce.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalProductRepository
import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.MerchantOrganizationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.commerce.domain.CartOfferLine
import com.kazemieh.rasteh.commerce.domain.CommerceOrderStatus
import com.kazemieh.rasteh.commerce.domain.CommerceReconciliationEvaluator
import com.kazemieh.rasteh.commerce.domain.CommerceStateMachine
import com.kazemieh.rasteh.commerce.domain.ExactPricingCalculator
import com.kazemieh.rasteh.commerce.domain.LedgerEntryAmount
import com.kazemieh.rasteh.commerce.domain.LedgerEntryType
import com.kazemieh.rasteh.commerce.persistence.CommerceLedgerEntryEntity
import com.kazemieh.rasteh.commerce.persistence.CommerceLedgerEntryRepository
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderEntity
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderLineEntity
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderLineRepository
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderRepository
import com.kazemieh.rasteh.commerce.persistence.CommerceReconciliationRunEntity
import com.kazemieh.rasteh.commerce.persistence.CommerceReconciliationRunRepository
import com.kazemieh.rasteh.trust.domain.VisitCodeCrypto
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.util.UUID

data class CheckoutLineRequest(val offerId: UUID, val quantity: Int)

data class CheckoutOrderResult(
    val order: CommerceOrderEntity,
    val lines: List<CommerceOrderLineEntity>,
    val pickupCode: String?,
)

@Service
class CommerceService(
    private val orderRepository: CommerceOrderRepository,
    private val orderLineRepository: CommerceOrderLineRepository,
    private val ledgerRepository: CommerceLedgerEntryRepository,
    private val reconciliationRunRepository: CommerceReconciliationRunRepository,
    private val shopOfferRepository: ShopOfferRepository,
    private val productRepository: CanonicalProductRepository,
    private val shopLocationRepository: CanonicalShopLocationRepository,
    private val merchantOrganizationRepository: MerchantOrganizationRepository,
    @Value("\${app.commerce.live-payments-enabled:false}") private val livePaymentsEnabled: Boolean,
) {
    @Transactional
    fun placeSingleShopOrder(
        userId: Long,
        items: List<CheckoutLineRequest>,
        walletPaidMinorUnits: Long,
        idempotencyKey: String,
    ): CheckoutOrderResult {
        require(livePaymentsEnabled) { "Live single-shop payments are disabled pending PSP/legal sign-off" }
        require(idempotencyKey.isNotBlank()) { "idempotencyKey must not be blank" }
        orderRepository.findByIdempotencyKey(idempotencyKey.trim())?.let { existing ->
            return CheckoutOrderResult(
                order = existing,
                lines = orderLineRepository.findAllByOrderId(existing.id),
                pickupCode = null,
            )
        }

        val cartLines = items.map { req ->
            val offer = shopOfferRepository.findLockedById(req.offerId)
                ?: throw NoSuchElementException("Offer not found: ${req.offerId}")
            val product = productRepository.findById(offer.productId)
                .orElseThrow { NoSuchElementException("Product not found for offer: ${req.offerId}") }
            CartOfferLine(
                offerId = offer.id,
                shopLocationId = offer.shopLocationId,
                title = product.title,
                saleMode = offer.saleMode,
                active = offer.active,
                stale = offer.stale,
                unitPriceMinorUnits = offer.priceMinorUnits,
                availableQuantity = (offer.onHand - offer.reserved).coerceAtLeast(0),
                quantity = req.quantity,
            )
        }

        val pricing = ExactPricingCalculator.priceSingleShopCart(cartLines, walletPaidMinorUnits)
        val pickupCode = VisitCodeCrypto.generateCode()
        val order = orderRepository.save(
            CommerceOrderEntity(
                userId = userId,
                shopLocationId = pricing.shopLocationId,
                status = CommerceOrderStatus.PLACED,
                payableTotalMinorUnits = pricing.payableTotalMinorUnits,
                walletPaidMinorUnits = pricing.walletPaidMinorUnits,
                gatewayPaidMinorUnits = pricing.gatewayPaidMinorUnits,
                pickupCodeHash = VisitCodeCrypto.hash(pickupCode),
                idempotencyKey = idempotencyKey.trim(),
            ),
        )
        val savedLines = orderLineRepository.saveAll(
            pricing.lines.map { line ->
                CommerceOrderLineEntity(
                    orderId = order.id,
                    offerId = line.offerId,
                    productTitleSnapshot = line.title,
                    unitPriceMinorUnits = line.unitPriceMinorUnits,
                    quantity = line.quantity,
                    lineTotalMinorUnits = line.lineTotalMinorUnits,
                )
            },
        )
        return CheckoutOrderResult(order = order, lines = savedLines, pickupCode = pickupCode)
    }

    @Transactional
    fun confirmVerifiedPayment(
        orderId: UUID,
        businessRef: String,
        verifiedAmountMinorUnits: Long,
        idempotencyKey: String,
    ): CommerceOrderEntity {
        val order = orderRepository.findById(orderId).orElseThrow { NoSuchElementException("Order not found") }
        ledgerRepository.findByIdempotencyKey(idempotencyKey.trim())?.let {
            return order
        }
        require(verifiedAmountMinorUnits == order.payableTotalMinorUnits) {
            "Verified payment amount does not match order payable total"
        }
        CommerceStateMachine.requireTransition(order.status, CommerceOrderStatus.PAID)
        ledgerRepository.save(
            CommerceLedgerEntryEntity(
                orderId = order.id,
                entryType = LedgerEntryType.CHARGE,
                amountMinorUnits = verifiedAmountMinorUnits,
                businessRef = businessRef.trim().take(120),
                idempotencyKey = idempotencyKey.trim().take(120),
            ),
        )
        order.status = CommerceOrderStatus.PAID
        return orderRepository.save(order)
    }

    @Transactional
    fun completePickup(merchantUserId: Long, orderId: UUID, candidateCode: String): CommerceOrderEntity {
        val order = orderRepository.findById(orderId).orElseThrow { NoSuchElementException("Order not found") }
        val shop = shopLocationRepository.findById(order.shopLocationId).orElse(null)
            ?: throw NoSuchElementException("Shop not found")
        val ownerId = merchantOrganizationRepository.findById(shop.merchantOrganizationId).map { it.ownerUserId }.orElse(null)
        if (ownerId != merchantUserId) throw SecurityException("Only the shop owner may complete pickup")
        require(order.pickupCodeUsedAt == null) { "Pickup code has already been used" }
        val expectedHash = order.pickupCodeHash ?: throw IllegalStateException("No pickup code configured")
        require(VisitCodeCrypto.matches(candidateCode, expectedHash)) { "Invalid pickup code" }
        CommerceStateMachine.requireTransition(order.status, CommerceOrderStatus.COMPLETED)
        order.status = CommerceOrderStatus.COMPLETED
        order.pickupCodeUsedAt = OffsetDateTime.now()
        return orderRepository.save(order)
    }

    @Transactional
    fun runReconciliation(): CommerceReconciliationRunEntity {
        val orders = orderRepository.findAll()
        var mismatched = 0
        orders.forEach { order ->
            val entries = ledgerRepository.findAllByOrderIdOrderByCreatedAtAsc(order.id)
                .map { LedgerEntryAmount(it.entryType, it.amountMinorUnits) }
            if (!CommerceReconciliationEvaluator.isBalanced(order.status, order.payableTotalMinorUnits, entries)) {
                mismatched++
            }
        }
        return reconciliationRunRepository.save(
            CommerceReconciliationRunEntity(
                checkedOrders = orders.size,
                mismatchedOrders = mismatched,
                status = if (mismatched == 0) "OK" else "MISMATCH_DETECTED",
            ),
        )
    }

    fun getOrderForUser(userId: Long, orderId: UUID): CommerceOrderEntity {
        val order = orderRepository.findById(orderId).orElseThrow { NoSuchElementException("Order not found") }
        if (order.userId != userId) throw SecurityException("Not authorized to view this order")
        return order
    }

    @Transactional
    fun requestCancel(userId: Long, orderId: UUID): CommerceOrderEntity {
        val order = getOrderForUser(userId, orderId)
        CommerceStateMachine.requireTransition(order.status, CommerceOrderStatus.CANCEL_REQUESTED)
        order.status = CommerceOrderStatus.CANCEL_REQUESTED
        return orderRepository.save(order)
    }

    @Transactional
    fun approveCancelAndRefund(
        adminUserId: Long,
        orderId: UUID,
        businessRef: String,
        idempotencyKey: String,
    ): CommerceOrderEntity {
        val cleanKey = idempotencyKey.trim()
        require(cleanKey.isNotEmpty()) { "idempotencyKey must not be blank" }
        val order = orderRepository.findById(orderId).orElseThrow { NoSuchElementException("Order not found") }
        ledgerRepository.findByIdempotencyKey(cleanKey)?.let { return order }

        CommerceStateMachine.requireTransition(order.status, CommerceOrderStatus.CANCELLED)
        order.status = CommerceOrderStatus.CANCELLED
        CommerceStateMachine.requireTransition(order.status, CommerceOrderStatus.REFUND_PENDING)
        order.status = CommerceOrderStatus.REFUND_PENDING

        // Release reserved stock for every order line
        orderLineRepository.findAllByOrderId(order.id).forEach { line ->
            shopOfferRepository.findLockedById(line.offerId)?.let { offer ->
                offer.reserved = (offer.reserved - line.quantity).coerceAtLeast(0)
                shopOfferRepository.save(offer)
            }
        }

        if (order.payableTotalMinorUnits > 0L) {
            ledgerRepository.save(
                CommerceLedgerEntryEntity(
                    orderId = order.id,
                    entryType = LedgerEntryType.REFUND,
                    amountMinorUnits = order.payableTotalMinorUnits,
                    businessRef = businessRef.trim().take(120),
                    idempotencyKey = cleanKey.take(120),
                    actorUserId = adminUserId,
                ),
            )
        }
        CommerceStateMachine.requireTransition(order.status, CommerceOrderStatus.REFUNDED)
        order.status = CommerceOrderStatus.REFUNDED
        return orderRepository.save(order)
    }
}
