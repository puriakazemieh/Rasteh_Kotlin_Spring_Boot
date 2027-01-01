package com.kazemieh.rasteh.exchange

import com.kazemieh.rasteh.marketplace.order.CreateOrderRequest
import com.kazemieh.rasteh.marketplace.order.MarketplaceOrderService
import com.kazemieh.rasteh.marketplace.order.OrderItemRequest
import com.kazemieh.rasteh.wallet.application.WalletService
import com.kazemieh.rasteh.wallet.persistence.entity.TransactionType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class Financing(
    private val db: JdbcTemplate,
    private val policy: ExchangePolicy,
    private val orders: MarketplaceOrderService,
    private val wallet: WalletService,
    private val addresses: com.kazemieh.rasteh.customer.address.persistence.AddressRepository,
    private val deliveryPrices: com.kazemieh.rasteh.order.application.DeliveryPrices,
    private val payments: com.kazemieh.rasteh.payment.application.PaymentService,
    @org.springframework.beans.factory.annotation.Value("\${app.payment.enabled:false}") private val gatewayEnabled: Boolean,
    @org.springframework.beans.factory.annotation.Value("\${app.wallet.enabled:false}") private val enabled: Boolean,
) {
    private fun lockUser(id: Long) {
        valid(db.queryForList("select id from users where id=? and is_active=true for update",
            Long::class.javaObjectType, id).size == 1)
    }

    fun grant(actor: Long, user: Long, limit: CreditLimit): CreditLimit {
        allowed(actor != user)
        valid(limit.amount in 0..policy.maxCredit)
        lockUser(user)
        if (db.update("update credit_accounts set ceiling=?,granted_by=?,updated_at=current_timestamp where user_id=?",
                limit.amount, actor, user) == 0) {
            db.update("insert into credit_accounts(user_id,ceiling,granted_by) values(?,?,?)", user, limit.amount, actor)
        }
        return limit
    }

    private fun limit(user: Long): Pair<Long, Long> {
        val ceiling = db.queryForList("select ceiling from credit_accounts where user_id=?",
            Long::class.javaObjectType, user).firstOrNull()?.coerceAtMost(policy.maxCredit) ?: 0L
        val reserved = db.queryForObject("""select coalesce(sum(d.amount),0) from credit_dues d
            join financed_orders f on f.order_id=d.order_id join marketplace_orders o on o.id=f.order_id
            where f.buyer_id=? and o.status<>'CANCELLED' and d.paid_at is null and f.first_method<>'GATEWAY_FULL'""",
            Long::class.javaObjectType, user) ?: 0L
        return ceiling to (ceiling - reserved).coerceAtLeast(0)
    }

    private data class Offer(val shop: Long, val owner: Long, val title: String, val price: Long, val stock: Int)
    private fun offer(actor: Long, product: Long): Offer {
        val rows = db.query("""select p.shop_id,s.owner_user_id,p.name,p.price,p.stock from shop_products p
            join shops s on s.id=p.shop_id where p.id=? and p.active=true and p.stock>0 and p.price>0
            and s.status='APPROVED' and s.type='BUYABLE'""",
            RowMapper { r, _ -> Offer(r.getLong(1), r.getLong(2), r.getString(3), r.getLong(4), r.getInt(5)) }, product)
        valid(rows.size == 1)
        return rows.first().also { allowed(it.owner != actor) }
    }

    private fun addressSnapshot(user: Long, delivery: String, addressId: Long?): String? {
        if (delivery == "PICKUP") {
            valid(addressId == null)
            return null
        }
        val address = addresses.findById(requireNotNull(addressId)).orElse(null)?.takeIf { it.user?.id == user }
        allowed(address != null)
        return address?.let { listOfNotNull(it.receiverName, it.receiverPhone, it.province,
            it.city, it.addressLine1, it.addressLine2, it.postalCode).joinToString("\n") }
    }

    fun quote(user: Long, product: Long, quantity: Int = 1, delivery: String = "PICKUP", addressId: Long? = null): CreditPlan {
        valid(quantity in 1..1000)
        val item = offer(user, product)
        val shipping = deliveryPrices.credit(delivery)
        addressSnapshot(user, delivery, addressId)
        val total = Math.addExact(Math.multiplyExact(item.price, quantity.toLong()), shipping)
        val (ceiling, available) = limit(user)
        val schedule = if (enabled && quantity <= item.stock && total in policy.count.toLong()..available) policy.schedule(total)
            else emptyList()
        return CreditPlan(product, item.title, total, ceiling, available, schedule,
            quantity = quantity, shipping = shipping, delivery = delivery, addressId = addressId, availableStock = item.stock,
            gatewayEnabled = gatewayEnabled,
            fullPayment = if (gatewayEnabled && quantity <= item.stock && total in 1..999_999_999L)
                Due(1, total, java.time.LocalDate.now(java.time.ZoneId.of("Asia/Tehran")).toString(), false) else null)
    }

    fun purchase(user: Long, request: Purchase): CreditPlan {
        val key = uuid(request.key)
        lockUser(user)
        val prior = db.queryForList("select order_id from financed_orders where buyer_id=? and request_id=?",
            Long::class.javaObjectType, user, key).firstOrNull()
        if (prior != null) {
            val plan = plan(user, prior)
            valid(plan.productId == request.productId && plan.total == request.expectedTotal &&
                plan.dues.map { it.copy(paid = false) } == request.schedule && plan.quantity == request.quantity &&
                plan.delivery == request.delivery && plan.addressId == request.addressId && plan.firstMethod == request.firstMethod)
            return resumeFirstPayment(user, plan)
        }
        val item = offer(user, request.productId)
        val quote = quote(user, request.productId, request.quantity, request.delivery, request.addressId)
        val bank = request.firstMethod in setOf("GATEWAY", "GATEWAY_FULL")
        valid(request.firstMethod == "WALLET" || bank && gatewayEnabled)
        val dues = if (request.firstMethod == "GATEWAY_FULL") listOfNotNull(quote.fullPayment) else quote.dues
        valid(dues.isNotEmpty() && dues == request.schedule && quote.total == request.expectedTotal)
        if (bank) valid(dues.first().amount <= 999_999_999L)
        val address = addressSnapshot(user, request.delivery, request.addressId)
        val note = listOfNotNull("خرید اعتباری", request.delivery, address).joinToString(" • ")
        val feeBps = if (request.firstMethod == "GATEWAY_FULL") 0 else policy.feeBps
        val order = orders.createFinanced(user, CreateOrderRequest(item.shop,
            listOf(OrderItemRequest(request.productId, request.quantity)), note), quote.shipping, bank)
        valid(order.totalAmount.longValueExact() == quote.total && order.shopId == item.shop)
        db.update("""insert into financed_orders(order_id,buyer_id,seller_id,product_id,request_id,fee_bps,
                quantity,shipping,delivery,address_snapshot,address_id,first_method)
            values(?,?,?,?,?,?,?,?,?,?,?,?)""", order.id, user, item.owner, request.productId, key, feeBps,
            request.quantity, quote.shipping, request.delivery, address, request.addressId, request.firstMethod)
        for (due in dues) {
            db.update("insert into credit_dues(order_id,sequence_no,amount,due_date) values(?,?,?,?)",
                order.id, due.number, due.amount, java.time.LocalDate.parse(due.date))
        }
        if (bank) return resumeFirstPayment(user, plan(user, order.id))
        val first = dues.first()
        wallet.addTransaction(user, (-first.amount).toBigDecimal(), TransactionType.PURCHASE,
            "پرداخت قسط نخست سفارش ${order.id}", "due:${order.id}:1")
        valid(db.update("update credit_dues set paid_at=current_timestamp where order_id=? and sequence_no=1", order.id) == 1)
        return plan(user, order.id)
    }

    fun resume(user: Long, id: Long): CreditPlan {
        lockUser(user)
        return resumeFirstPayment(user, plan(user, id))
    }

    private fun resumeFirstPayment(user: Long, plan: CreditPlan): CreditPlan {
        if (plan.firstMethod !in setOf("GATEWAY", "GATEWAY_FULL") || plan.status != "PENDING" || plan.dues.first().paid) return plan
        val link = payments.startCheckoutTarget(user, "CREDIT_FIRST", plan.orderId.toString(),
            Math.multiplyExact(plan.dues.first().amount, 10L))
        return plan.copy(paymentUrl = link.url, receiptId = link.receiptId)
    }

    private fun plan(user: Long, order: Long, credit: Pair<Long, Long> = limit(user)): CreditPlan {
        val rows = db.query("""select f.product_id,p.name,o.total_amount,o.status,f.quantity,f.shipping,f.delivery,f.address_id,f.first_method from financed_orders f
            join marketplace_orders o on o.id=f.order_id join shop_products p on p.id=f.product_id
            where f.order_id=? and f.buyer_id=?""", RowMapper { r, _ ->
            CreditPlan(r.getLong(1), r.getString(2), r.getLong(3), credit.first, credit.second,
                emptyList(), order, r.getString(4), quantity = r.getInt(5), shipping = r.getLong(6),
                delivery = r.getString(7), addressId = r.getObject(8)?.let { (it as Number).toLong() },
                firstMethod = r.getString(9), gatewayEnabled = gatewayEnabled)
        }, order, user)
        allowed(rows.size == 1)
        val dues = db.query("""select sequence_no,amount,due_date,paid_at from credit_dues
            where order_id=? order by sequence_no""", RowMapper { r, _ ->
            Due(r.getInt(1), r.getLong(2), r.getDate(3).toString(), r.getTimestamp(4) != null)
        }, order)
        return rows.first().copy(dues = dues)
    }

    fun mine(user: Long): List<CreditPlan> {
        val credit = limit(user)
        return db.queryForList("select order_id from financed_orders where buyer_id=? order by order_id desc",
            Long::class.javaObjectType, user).map { plan(user, it, credit) }
    }

    fun pay(user: Long, order: Long, payment: PayDue): CreditPlan {
        lockUser(user)
        val plan = plan(user, order)
        val due = plan.dues.firstOrNull { it.number == payment.number }
        valid(due != null && due.amount == payment.expectedAmount)
        if (due!!.paid) return plan
        // Only completed orders are final in MarketplaceOrderService. Earlier orders may be cancelled.
        valid(plan.status == "COMPLETED" && plan.dues.first { !it.paid } == due)
        valid(db.update("""update credit_dues set paid_at=current_timestamp
            where order_id=? and sequence_no=? and paid_at is null""", order, due.number) == 1)
        wallet.addTransaction(user, (-due.amount).toBigDecimal(), TransactionType.PURCHASE,
            "پرداخت قسط سفارش $order", "due:$order:${due.number}")
        return plan(user, order)
    }
}
