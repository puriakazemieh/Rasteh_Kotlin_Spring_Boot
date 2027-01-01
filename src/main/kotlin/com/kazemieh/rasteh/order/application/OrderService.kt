package com.kazemieh.rasteh.order.application

import com.fasterxml.jackson.databind.JsonNode
import com.kazemieh.rasteh.order.api.dto.CheckoutLine
import com.kazemieh.rasteh.order.api.dto.CheckoutQuote
import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.shared.error.ConflictException
import org.springframework.beans.factory.annotation.Value
import com.fasterxml.jackson.databind.ObjectMapper
import com.kazemieh.rasteh.cart.persistence.CartRepository
import com.kazemieh.rasteh.catalog.persistence.InventoryRepository
import com.kazemieh.rasteh.catalog.persistence.ProductVariantRepository
import com.kazemieh.rasteh.customer.address.persistence.AddressRepository
import com.kazemieh.rasteh.identity.application.exception.UserNotFoundException
import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.order.api.dto.AdminUpdateShippingRequest
import com.kazemieh.rasteh.order.api.dto.CreateOrderRequest
import com.kazemieh.rasteh.order.api.dto.OrderDetailResponse
import com.kazemieh.rasteh.order.api.dto.OrderTrackingResponse
import com.kazemieh.rasteh.order.api.mapper.OrderMapper
import com.kazemieh.rasteh.order.application.exception.*
import com.kazemieh.rasteh.order.persistence.OrderRepository
import com.kazemieh.rasteh.order.persistence.entity.OrderEntity
import com.kazemieh.rasteh.order.persistence.entity.OrderItemEntity
import com.kazemieh.rasteh.order.persistence.entity.OrderStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.OffsetDateTime

@Service
class OrderService(
    private val orderRepository: OrderRepository,
    private val userRepository: UserRepository,
    private val addressRepository: AddressRepository,
    private val productVariantRepository: ProductVariantRepository,
    private val inventoryRepository: InventoryRepository,
    private val cartRepository: CartRepository,
    private val objectMapper: ObjectMapper,
    private val walletService: com.kazemieh.rasteh.wallet.application.WalletService,
    private val deliveryPrices: DeliveryPrices = DeliveryPrices(0, -1),
    @Value("\${app.payment.enabled:false}") private val gatewayEnabled: Boolean = false,
    private val payments: com.kazemieh.rasteh.payment.persistence.PaymentRepository? = null,
    private val discounts: com.kazemieh.rasteh.discount.persistence.DiscountRepository? = null,
) {

    @Transactional(readOnly = true)
    fun listMyOrders(userId: Long) =
        orderRepository.findAllByUserIdOrderByCreatedAtDesc(userId).map(OrderMapper::toOrderResponse)

    @Transactional(readOnly = true)
    fun getMyOrder(userId: Long, orderId: Long): OrderDetailResponse {
        val o = orderRepository.findByIdAndUserId(orderId, userId) ?: throw OrderNotFoundException(orderId)
        return OrderMapper.toDetailResponse(o, objectMapper)
    }

    @Transactional(readOnly = true)
    fun isPayOnDelivery(user: Long, id: Long): Boolean = orderRepository.findByIdAndUserId(id, user)?.paymentMode == "COD"

    @Transactional(readOnly = true)
    fun isQuotedOrder(user: Long, id: Long): Boolean = orderRepository.findByIdAndUserId(id, user)?.checkoutKey != null

    @Transactional
    fun lockOrderForCallback(user: Long, id: Long) {
        orderRepository.findByIdAndUserIdForUpdate(id, user) ?: throw OrderNotFoundException(id)
    }

    @Transactional
    fun lockMyOrderForPayment(userId: Long, orderId: Long) {
        val order = orderRepository.findByIdAndUserIdForUpdate(orderId, userId) ?: throw OrderNotFoundException(orderId)
        if (order.status != OrderStatus.PLACED || order.paymentMode == "COD" || order.gatewayPaidAmount.signum() <= 0) {
            throw ConflictException("Order is not payable", "ORDER_NOT_PAYABLE")
        }
    }
    
    @Transactional(readOnly = true)
    fun getOrderByIdForPayment(orderId: Long): OrderEntity {
        return orderRepository.findById(orderId).orElseThrow { OrderNotFoundException(orderId) }
    }

    @Transactional(readOnly = true)
    fun trackOrder(orderId: Long): OrderTrackingResponse {
        val order = orderRepository.findById(orderId).orElseThrow { OrderNotFoundException(orderId) }
        return OrderMapper.toOrderTrackingResponse(order)
    }

    @Transactional(readOnly = true)
    fun trackMyOrder(userId: Long, orderId: Long): OrderTrackingResponse {
        val order = orderRepository.findByIdAndUserId(orderId, userId) ?: throw OrderNotFoundException(orderId)
        return OrderMapper.toOrderTrackingResponse(order)
    }

    @Transactional
    fun quote(userId: Long, req: CreateOrderRequest): CheckoutQuote = calculate(userId, req)

    private fun calculate(userId: Long, req: CreateOrderRequest,
        lockedDiscount: com.kazemieh.rasteh.discount.persistence.entity.DiscountEntity? = null,
    ): CheckoutQuote {
        val quantities = quantities(req)
        val address = address(userId, req.addressId)
        val variants = productVariantRepository.findWithAllOptionsByIds(quantities.keys.toList()).associateBy { it.id }
        val inventory = inventoryRepository.findAllById(quantities.keys).associateBy { it.variantId }
        val lines = quantities.map { (id, qty) ->
            val variant = variants[id] ?: throw VariantNotFoundException(id)
            if (!variant.isActive) throw VariantInactiveException(id)
            val available = inventory[id]?.let { (it.onHand - it.reserved).coerceAtLeast(0) } ?: 0
            CheckoutLine(id, qty, checkoutRial(variant.discountedPrice ?: variant.price), available)
        }
        val subtotal = lines.sumOf { Math.multiplyExact(it.unitPrice, it.quantity.toLong()) }
        val shipping = deliveryPrices.cart(req.delivery)
        val discount = calculateDiscount(lockedDiscount ?: appliedDiscount(userId, quantities), subtotal)
        val total = Math.addExact(subtotal - discount, shipping)
        if (total !in 0..9_999_999_999) throw BadRequestException("Invalid order total", "INVALID_CHECKOUT_TOTAL")
        if (req.paymentMode !in setOf("GATEWAY", "COD")) {
            throw BadRequestException("Unsupported payment method", "INVALID_PAYMENT_MODE")
        }
        val wallet = if (req.useWallet && req.paymentMode != "COD") walletService.getBalance(userId).balance.wholeRialBalance()
            .min(total.toBigDecimal()).longValueExact() else 0
        return CheckoutQuote(lines, address.id, req.delivery, req.paymentMode, subtotal, shipping,
            total, wallet, total - wallet, gatewayEnabled, discount, deliveryPrices.pickupDestination())
    }

    private fun checkoutRial(price: BigDecimal): Long = try {
        price.longValueExact()
    } catch (_: ArithmeticException) {
        throw BadRequestException("Catalog price is not a whole rial amount", "INVALID_CHECKOUT_PRICE")
    }

    private fun BigDecimal.wholeRialBalance(): BigDecimal =
        movePointRight(1).max(BigDecimal.ZERO).setScale(0, RoundingMode.DOWN)

    private fun appliedDiscount(user: Long, quantities: Map<Long, Int>): com.kazemieh.rasteh.discount.persistence.entity.DiscountEntity? {
        val cart = cartRepository.findWithItemsByUserId(user) ?: return null
        val actual = cart.items.filterNot { it.savedForLater }.associate { it.variantId to it.qty }
        return cart.discount.takeIf { actual == quantities }
    }

    private fun calculateDiscount(discount: com.kazemieh.rasteh.discount.persistence.entity.DiscountEntity?, subtotal: Long): Long {
        if (discount == null || !discount.isActive || discount.usageLimit?.let { discount.usageCount >= it } == true) return 0
        val now = OffsetDateTime.now()
        val gross = subtotal.toBigDecimal()
        if (discount.startDate?.isAfter(now) == true || discount.endDate?.isBefore(now) == true ||
            discount.minOrderAmount?.let { gross < it } == true) return 0
        val value = when (discount.type) {
            com.kazemieh.rasteh.discount.persistence.entity.DiscountType.FIXED_AMOUNT -> discount.value
            com.kazemieh.rasteh.discount.persistence.entity.DiscountType.PERCENTAGE ->
                gross.multiply(discount.value).movePointLeft(2).let { discount.maxDiscountAmount?.min(it) ?: it }
        }
        return value.min(gross).max(BigDecimal.ZERO).setScale(0, java.math.RoundingMode.DOWN).longValueExact()
    }

    private fun quantities(req: CreateOrderRequest): Map<Long, Int> {
        if (req.items.isEmpty()) throw EmptyOrderException()
        if (req.items.size > 100 || req.items.any { it.qty !in 1..1000 }) {
            throw BadRequestException("Invalid order quantity", "INVALID_CHECKOUT_QUANTITY")
        }
        return req.items.groupBy { it.variantId }.toSortedMap().mapValues { (_, lines) -> lines.sumOf { it.qty } }
    }

    private fun address(userId: Long, id: Long?) = when (id) {
        null -> addressRepository.findFirstByUserIdAndIsDefaultTrue(userId)
        else -> addressRepository.findById(id).orElse(null)?.takeIf { it.user?.id == userId }
    } ?: throw AddressNotFoundForUserException(id ?: -1)

    @Transactional
    fun create(userId: Long, req: CreateOrderRequest): OrderDetailResponse {
        if (req.items.isEmpty()) throw EmptyOrderException()

        val key = req.checkoutKey
        val expected = req.expected
        if ((key == null) != (expected == null) || (key != null && (key.isBlank() || key.length > 100))) {
            throw BadRequestException("Checkout quote and request key are required together", "INVALID_CHECKOUT")
        }
        val user = if (key == null) userRepository.findById(userId).orElseThrow { UserNotFoundException() }
            else userRepository.lockAccount(userId) ?: throw UserNotFoundException()
        val fingerprint = key?.let { objectMapper.writeValueAsString(req) }
        if (key != null) orderRepository.findByUserIdAndCheckoutKey(userId, key)?.let { previous ->
            if (previous.checkoutFingerprint != fingerprint) throw ConflictException("Checkout key already used", "CHECKOUT_CONFLICT")
            return OrderMapper.toDetailResponse(previous, objectMapper)
        }

        val address = address(userId, req.addressId)
        val normalizedItems = quantities(req)
        val invRows = inventoryRepository.findAllForUpdate(normalizedItems.keys.toList()).associateBy { it.variantId }
        val coupon = if (expected != null) appliedDiscount(userId, normalizedItems)?.id?.let { discounts?.lockForCheckout(it) } else null
        if (req.useWallet && req.paymentMode != "COD") walletService.lockForCheckout(userId)
        val quote = if (expected != null) calculate(userId, req, coupon) else null
        if (quote != null && expected != null) {
            val actualLines = quote.lines.map { it.copy(available = 0) }
            val expectedLines = expected.lines.map { it.copy(available = 0) }
            if (quote.copy(lines = actualLines) != expected.copy(lines = expectedLines)) {
                throw ConflictException("Checkout quote changed", "CHECKOUT_CHANGED")
            }
            if (quote.paymentMode == "GATEWAY" && quote.payable > 0 && !quote.gatewayEnabled) {
                throw ConflictException("Payment gateway not available", "PAYMENT_UNAVAILABLE")
            }
        }

        val variantIds = req.items.map { it.variantId }.distinct()
        
        // Find variants with their options to create options snapshot
        val variants = productVariantRepository.findWithAllOptionsByIds(variantIds).associateBy { it.id }

        // 2) validate variants + محاسبه subtotal
        var subtotal = BigDecimal.ZERO


        for ((variantId, qty) in normalizedItems) {
            val v = variants[variantId] ?: throw VariantNotFoundException(variantId)
            if (!v.isActive) throw VariantInactiveException(variantId)

            val effectivePrice = v.discountedPrice ?: v.price
            subtotal = subtotal.add(effectivePrice.multiply(qty.toBigDecimal()))
        }

        val shipping = deliveryPrices.cart(req.delivery).toBigDecimal()
        val total = subtotal.add(shipping).subtract((quote?.discount ?: 0L).toBigDecimal())

        // Wallet Logic
        var walletPaid = BigDecimal.ZERO
        if (req.useWallet && req.paymentMode != "COD") {
            val wallet = walletService.getOrCreateWallet(userId)
            walletPaid = total.min(wallet.balance.wholeRialBalance())
            if (walletPaid > BigDecimal.ZERO) {
                walletService.addTransaction(
                    userId = userId,
                    amount = walletPaid.movePointLeft(1).negate(),
                    type = com.kazemieh.rasteh.wallet.persistence.entity.TransactionType.PURCHASE,
                    description = "خرید محصول - کسر از کیف پول",
                    referenceId = null // Will update after order save
                )
            }
        }
        val gatewayPaid = total.subtract(walletPaid)
        if (quote != null && (subtotal.compareTo(quote.subtotal.toBigDecimal()) != 0 ||
                walletPaid.compareTo(quote.wallet.toBigDecimal()) != 0 ||
                normalizedItems.keys.any { id ->
                    val v = variants.getValue(id)
                    (v.discountedPrice ?: v.price).compareTo(quote.lines.first { it.variantId == id }.unitPrice.toBigDecimal()) != 0
                })) throw ConflictException("Checkout quote changed", "CHECKOUT_CHANGED")

        // 3) lock inventory rows + reserve
        for ((variantId, qty) in normalizedItems) {
            val inv = invRows[variantId] ?: throw NotEnoughStockException(variantId)
            val available = inv.onHand - inv.reserved
            if (available < qty) throw NotEnoughStockException(variantId)
        }
        for ((variantId, qty) in normalizedItems) {
            val inv = invRows.getValue(variantId)
            inv.reserved += qty
        }

        // 4) create order + items snapshots
        val addressSnapshot: JsonNode = objectMapper.valueToTree(
            mapOf(
                "receiverName" to address.receiverName,
                "receiverPhone" to address.receiverPhone,
                "country" to address.country,
                "province" to address.province,
                "city" to address.city,
                "addressLine1" to address.addressLine1,
                "addressLine2" to address.addressLine2,
                "postalCode" to address.postalCode,
                "delivery" to req.delivery,
                "pickupDestination" to deliveryPrices.pickupDestination().takeIf { req.delivery == "PICKUP" },
            )
        )

        val order = OrderEntity(
            user = user,
            status = if (gatewayPaid > BigDecimal.ZERO) OrderStatus.PLACED else OrderStatus.PROCESSING,
            subtotalPrice = subtotal,
            shippingPrice = shipping,
            totalPrice = total,
            walletPaidAmount = walletPaid,
            gatewayPaidAmount = gatewayPaid,
            addressSnapshot = addressSnapshot,
            checkoutKey = key,
            checkoutFingerprint = fingerprint,
            paymentMode = if (key != null) req.paymentMode else null,
            checkoutDiscountId = coupon?.id?.takeIf { (quote?.discount ?: 0) > 0 },
            checkoutDiscount = (quote?.discount ?: 0L).toBigDecimal(),
        )

        for ((variantId, qty) in normalizedItems) {
            val v = variants.getValue(variantId)
            val effectivePrice = v.discountedPrice ?: v.price
            val optionsSnapshotMap = v.optionValues.associate { it.optionType.name to it.value }
            val optionsSnapshot = objectMapper.valueToTree<JsonNode>(optionsSnapshotMap)
            
            order.items.add(
                OrderItemEntity(
                    order = order,
                    variantId = variantId,
                    qty = qty,
                    unitPriceSnapshot = effectivePrice,
                    titleSnapshot = v.product?.title ?: "",
                    optionsSnapshot = optionsSnapshot
                )
            )
        }

        order.checkoutDiscountId?.let { id ->
            if (discounts?.consumeForCheckout(id) != 1) throw ConflictException("Checkout discount changed", "CHECKOUT_CHANGED")
        }
        val saved = orderRepository.save(order)
        if (key != null && (req.paymentMode == "COD" || gatewayPaid.signum() == 0)) {
            removePurchasedCartItems(userId, saved)
        }
        return OrderMapper.toDetailResponse(saved, objectMapper)
    }

    @Transactional
    fun clearCartAfterSuccessfulPayment(orderId: Long) {
        val order = orderRepository.findById(orderId).orElse(null)
        val userId = order?.user?.id
        if (userId != null) {
            removePurchasedCartItems(userId, order)
        }
    }

    private fun removePurchasedCartItems(userId: Long, order: OrderEntity) {
        val purchased = order.items.associate { it.variantId to it.qty }
        cartRepository.findWithItemsByUserId(userId)?.let { cart ->
            if (order.checkoutDiscountId != null && cart.discount?.id == order.checkoutDiscountId) cart.discount = null
            cart.items.removeAll { item ->
                val qty = purchased[item.variantId]
                if (qty == null || item.savedForLater) false else {
                    item.qty -= qty
                    item.qty <= 0
                }
            }
            cartRepository.save(cart)
        }
    }

    @Transactional
    fun cancelMyOrder(userId: Long, orderId: Long) {
        val o = orderRepository.findByIdAndUserIdForUpdate(orderId, userId) ?: throw OrderNotFoundException(orderId)
        validateQuotedCancellation(o)

        if (o.status != OrderStatus.PLACED && o.status != OrderStatus.PROCESSING) {
            throw OrderStatusNotAllowedException()
        }

        // release reserved
        val variantIds = o.items.map { it.variantId }.distinct()
        val invRows = inventoryRepository.findAllForUpdate(variantIds).associateBy { it.variantId }

        for (it in o.items) {
            val inv = invRows[it.variantId] ?: continue
            inv.reserved = (inv.reserved - it.qty).coerceAtLeast(0)
        }

        refundQuotedWallet(o)
        o.status = OrderStatus.CANCELLED
    }

    private fun validateQuotedCancellation(order: OrderEntity) {
        if (order.checkoutKey != null && payments?.findAllByOrderId(order.id).orEmpty().any {
                it.status == com.kazemieh.rasteh.payment.persistence.entity.PaymentStatus.SUCCESS ||
                    it.status == com.kazemieh.rasteh.payment.persistence.entity.PaymentStatus.PENDING && it.authority.isNotBlank()
            }) throw ConflictException("Payment must be reconciled before cancelling this order", "PAYMENT_RECONCILIATION_REQUIRED")
    }

    private fun refundQuotedWallet(order: OrderEntity) {
        order.checkoutDiscountId?.let { id -> discounts?.lockForCheckout(id)?.let {
            it.usageCount = (it.usageCount - 1).coerceAtLeast(0)
        } }
        if (order.checkoutKey != null && order.walletPaidAmount.signum() > 0) {
            walletService.addTransaction(requireNotNull(order.user).id, order.walletPaidAmount.movePointLeft(1),
                com.kazemieh.rasteh.wallet.persistence.entity.TransactionType.REFUND,
                "بازگشت کیف پول سفارش لغوشده", "checkout-cancel:${order.id}")
        }
    }

    // --- Admin / system status update ---
    @Transactional
    fun updateStatus(orderId: Long, newStatus: OrderStatus) {
        val o = orderRepository.lockById(orderId) ?: throw OrderNotFoundException(orderId)
        if (newStatus == OrderStatus.CANCELLED) validateQuotedCancellation(o)
        if (o.checkoutKey != null && o.paymentMode == "GATEWAY" && o.status == OrderStatus.PLACED &&
            newStatus == OrderStatus.PROCESSING && payments?.findAllByOrderId(orderId).orEmpty().none {
                it.status == com.kazemieh.rasteh.payment.persistence.entity.PaymentStatus.SUCCESS
            }) throw ConflictException("Payment has not been verified", "PAYMENT_UNCONFIRMED")
        val allowed = when (o.status) {
            OrderStatus.PLACED -> newStatus in setOf(OrderStatus.PROCESSING, OrderStatus.CANCELLED)
            OrderStatus.PROCESSING -> newStatus in setOf(OrderStatus.SHIPPING, OrderStatus.CANCELLED)
            OrderStatus.SHIPPING -> newStatus == OrderStatus.COMPLETED
            OrderStatus.COMPLETED -> false
            OrderStatus.CANCELLED -> false
        }
        if (!allowed) throw OrderStatusNotAllowedException()

        if (newStatus == OrderStatus.COMPLETED) {
            val variantIds = o.items.map { it.variantId }.distinct()
            val invRows = inventoryRepository.findAllForUpdate(variantIds).associateBy { it.variantId }

            for (it in o.items) {
                val inv = invRows[it.variantId] ?: throw NotEnoughStockException(it.variantId)
                if (inv.reserved < it.qty || inv.onHand < it.qty) throw NotEnoughStockException(it.variantId)

                inv.reserved -= it.qty
                inv.onHand -= it.qty
            }
        }

        if (newStatus == OrderStatus.CANCELLED && o.status in setOf(OrderStatus.PLACED, OrderStatus.PROCESSING)) {
            val variantIds = o.items.map { it.variantId }.distinct()
            val invRows = inventoryRepository.findAllForUpdate(variantIds).associateBy { it.variantId }
            for (it in o.items) {
                invRows[it.variantId]?.let { inv ->
                    inv.reserved = (inv.reserved - it.qty).coerceAtLeast(0)
                }
            }
        }

        if (newStatus == OrderStatus.CANCELLED) refundQuotedWallet(o)
        o.status = newStatus
    }

    @Transactional
    fun updateShipping(orderId: Long, req: AdminUpdateShippingRequest) {
        val o = orderRepository.findById(orderId).orElseThrow { OrderNotFoundException(orderId) }

        if (req.shippingCarrier != null) o.shippingCarrier = req.shippingCarrier.trim().ifBlank { null }
        if (req.trackingCode != null) o.trackingCode = req.trackingCode.trim().ifBlank { null }

        if (req.markShipped && o.status == OrderStatus.PROCESSING) {
            o.status = OrderStatus.SHIPPING
            o.shippedAt = OffsetDateTime.now()
        }
    }
}
