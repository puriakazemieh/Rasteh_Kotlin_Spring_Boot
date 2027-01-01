package com.kazemieh.rasteh.marketplace.order

import com.kazemieh.rasteh.identity.application.exception.UserNotFoundException
import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.marketplace.domain.OrderStatus
import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.domain.ShopType
import com.kazemieh.rasteh.marketplace.order.entity.MarketplaceOrderEntity
import com.kazemieh.rasteh.marketplace.order.entity.MarketplaceOrderItemEntity
import com.kazemieh.rasteh.marketplace.persistence.ShopProductRepository
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.shared.error.MarketplaceInsufficientStockException
import com.kazemieh.rasteh.shared.error.MarketplaceOrderNotFoundException
import com.kazemieh.rasteh.shared.error.OrderVendorMismatchException
import com.kazemieh.rasteh.shared.error.ProductNotPurchasableException
import com.kazemieh.rasteh.shared.error.ShopNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal

@Service
class MarketplaceOrderService(
    private val published: com.kazemieh.rasteh.canonical.application.PublishedInventory,
    private val credit: com.kazemieh.rasteh.exchange.CreditLifecycle,
    private val orderRepository: MarketplaceOrderRepository,
    private val shopRepository: ShopRepository,
    private val productRepository: ShopProductRepository,
    private val userRepository: UserRepository,
) {

    /** ثبتِ سفارشِ تک‌ونـدوری — اعتبارسنجی، کسرِ موجودی، محاسبهٔ مبلغ. */
    @Transactional
    fun create(userId: Long, req: CreateOrderRequest): OrderResponse = createOrder(userId, req, OrderStatus.CONFIRMED)

    @Transactional
    fun createFinanced(userId: Long, req: CreateOrderRequest, shipping: Long, paymentPending: Boolean): OrderResponse =
        createOrder(userId, req, if (paymentPending) OrderStatus.PENDING else OrderStatus.CONFIRMED, shipping)

    private fun createOrder(userId: Long, req: CreateOrderRequest, initialStatus: OrderStatus, shipping: Long = 0): OrderResponse {
        val shop = shopRepository.findById(req.shopId).orElseThrow { ShopNotFoundException(req.shopId) }
        if (shop.status != ShopStatus.APPROVED || shop.type != ShopType.BUYABLE) {
            throw ProductNotPurchasableException(req.shopId)
        }
        val customer = userRepository.findById(userId).orElseThrow { UserNotFoundException() }

        val order = MarketplaceOrderEntity(shop = shop, customer = customer, status = initialStatus, note = req.note?.trim())
        var total = shipping.toBigDecimal()

        for (line in req.items.sortedBy { it.productId }) {
            if (line.quantity <= 0) throw com.kazemieh.rasteh.shared.error.InvalidQuantityException(line.quantity)
            val product = productRepository.findByIdForUpdate(line.productId) ?: throw ProductNotPurchasableException(line.productId)
            // تک‌ونـدوری: هر کالا باید از همین فروشگاه باشد.
            if (product.shop?.id != shop.id) throw OrderVendorMismatchException()
            if (!product.active || product.price <= BigDecimal.ZERO) throw ProductNotPurchasableException(product.id)
            if (product.stock < line.quantity) throw MarketplaceInsufficientStockException(product.id)

            published.change(product, -line.quantity)
            product.stock -= line.quantity
            val lineTotal = product.price.multiply(BigDecimal(line.quantity))
            total = total.add(lineTotal)
            order.items.add(
                MarketplaceOrderItemEntity(
                    order = order,
                    product = product,
                    productName = product.name,
                    unitPrice = product.price,
                    quantity = line.quantity,
                    lineTotal = lineTotal,
                )
            )
        }
        order.totalAmount = total
        shop.salesCount += req.items.sumOf { it.quantity }
        return OrderMapper.toResponse(orderRepository.save(order))
    }

    @Transactional(readOnly = true)
    fun listMine(userId: Long): List<OrderResponse> =
        orderRepository.findAllByCustomerIdOrderByIdDesc(userId).map(OrderMapper::toResponse)

    @Transactional(readOnly = true)
    fun listForShop(userId: Long, isAdmin: Boolean, shopId: Long): List<OrderResponse> {
        val shop = shopRepository.findById(shopId).orElseThrow { ShopNotFoundException(shopId) }
        if (!isAdmin && shop.owner?.id != userId) throw MarketplaceOrderNotFoundException(shopId)
        return orderRepository.findAllByShopIdOrderByIdDesc(shopId).map(OrderMapper::toResponse)
    }

    @Transactional(readOnly = true)
    fun get(userId: Long, isAdmin: Boolean, orderId: Long): OrderResponse {
        val order = orderRepository.findById(orderId).orElseThrow { MarketplaceOrderNotFoundException(orderId) }
        val isCustomer = order.customer?.id == userId
        val isVendor = order.shop?.owner?.id == userId
        if (!isAdmin && !isCustomer && !isVendor) throw MarketplaceOrderNotFoundException(orderId)
        return OrderMapper.toResponse(order)
    }

    /** به‌روزرسانیِ وضعیت — فروشنده/ادمین هر وضعیتی؛ خریدار فقط لغو. */
    @Transactional
    fun updateStatus(userId: Long, isAdmin: Boolean, orderId: Long, statusRaw: String): OrderResponse {
        val order = orderRepository.lockOrder(orderId).orElseThrow { MarketplaceOrderNotFoundException(orderId) }
        // A suspended/non-active shop may not perform fulfilment mutations. Customer cancellation remains available.
        if (order.shop?.status != ShopStatus.APPROVED && order.customer?.id != userId) {
            throw MarketplaceOrderNotFoundException(orderId)
        }
        val status = runCatching { OrderStatus.valueOf(statusRaw) }.getOrNull()
            ?: throw MarketplaceOrderNotFoundException(orderId)
        if (order.status == OrderStatus.PENDING && credit.awaitsGateway(orderId)) {
            throw com.kazemieh.rasteh.shared.error.ConflictException("Credit payment is awaiting verification", "CREDIT_PAYMENT_PENDING")
        }
        val isVendor = order.shop?.owner?.id == userId
        val isCustomer = order.customer?.id == userId
        val allowed = when (order.status) {
            OrderStatus.PENDING -> status in setOf(OrderStatus.CONFIRMED, OrderStatus.CANCELLED)
            OrderStatus.CONFIRMED -> status in setOf(OrderStatus.PREPARING, OrderStatus.CANCELLED)
            OrderStatus.PREPARING -> status in setOf(OrderStatus.READY, OrderStatus.CANCELLED)
            OrderStatus.READY -> status == OrderStatus.COMPLETED
            OrderStatus.COMPLETED, OrderStatus.CANCELLED -> false
        }
        if (!allowed) throw com.kazemieh.rasteh.shared.error.InvalidOrderStatusException(status.name)
        when {
            isAdmin || isVendor -> order.status = status
            isCustomer && status == OrderStatus.CANCELLED && order.status in setOf(OrderStatus.PENDING, OrderStatus.CONFIRMED) -> order.status = status
            else -> throw MarketplaceOrderNotFoundException(orderId)
        }
        if (status == OrderStatus.COMPLETED) order.completedAt = java.time.OffsetDateTime.now()
        if (status == OrderStatus.CANCELLED) {
            credit.cancel(order)
            order.items.sortedBy { it.product?.id }.forEach { line ->
                val product = requireNotNull(productRepository.findByIdForUpdate(requireNotNull(line.product).id))
                published.change(product, line.quantity)
                product.stock += line.quantity
            }
            order.shop?.let { it.salesCount = (it.salesCount - order.items.sumOf { line -> line.quantity }).coerceAtLeast(0) }
        }
        return OrderMapper.toResponse(order)
    }
}
