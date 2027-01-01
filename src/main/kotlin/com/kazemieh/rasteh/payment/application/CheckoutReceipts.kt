package com.kazemieh.rasteh.payment.application

import com.kazemieh.rasteh.order.application.OrderService
import com.kazemieh.rasteh.order.persistence.entity.OrderStatus
import com.kazemieh.rasteh.payment.persistence.PaymentRepository
import com.kazemieh.rasteh.payment.persistence.entity.PaymentEntity
import com.kazemieh.rasteh.payment.persistence.entity.PaymentStatus
import com.kazemieh.rasteh.shared.error.ConflictException
import com.kazemieh.rasteh.shared.error.NotFoundException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

data class ReceiptLine(val title: String, val quantity: Int, val unitPrice: Long)

data class CheckoutReceipt(
    val status: String,
    val amount: Long?,
    val reference: String?,
    val orderId: Long? = null,
    val lines: List<ReceiptLine> = emptyList(),
    val total: Long? = null,
    val shipping: Long? = null,
    val wallet: Long? = null,
    val canResume: Boolean = false,
    val kind: String = "CART",
    val target: String? = null,
)
data class CheckoutPaymentLink(val url: String?, val receiptId: String)

@Service
class CheckoutReceipts(
    private val orders: OrderService,
    private val payments: PaymentRepository,
    private val db: JdbcTemplate,
) {
    @Transactional(readOnly = true)
    fun get(user: Long, id: String): CheckoutReceipt {
        val key = id.substringAfter('-').toLongOrNull() ?: missing()
        if (id.startsWith("order-")) {
            val order = orders.getMyOrder(user, key)
            val confirmed = payments.findAllByOrderId(key).firstOrNull { it.status == PaymentStatus.SUCCESS }
            val receipt = when {
                order.status.toString() == OrderStatus.CANCELLED.name -> CheckoutReceipt("CANCELLED", null, null, key)
                confirmed != null -> receipt(confirmed)
                order.totalPrice.signum() == 0 && order.status != OrderStatus.PLACED.name -> CheckoutReceipt("FREE_ORDER", 0, null, key)
                orders.isPayOnDelivery(user, key) -> CheckoutReceipt("COD_PLACED", order.totalPrice.longValueExact(), null, key)
                order.gatewayPaidAmount.signum() == 0 && order.status.toString() != OrderStatus.PLACED.name ->
                    CheckoutReceipt("PAID", order.totalPrice.longValueExact(), null, key)
                else -> CheckoutReceipt("PENDING", order.gatewayPaidAmount.longValueExact(), null, key,
                    canResume = order.status == OrderStatus.PLACED.name && order.gatewayPaidAmount.signum() > 0)
            }
            return receipt.copy(
                lines = order.items.map { ReceiptLine(it.title, it.qty, it.unitPrice.longValueExact()) },
                total = order.totalPrice.longValueExact(), shipping = order.shippingPrice.longValueExact(),
                wallet = order.walletPaidAmount.longValueExact(),
            )
        }
        if (!id.startsWith("payment-")) missing()
        val payment = payments.findById(key).orElse(null)?.takeIf { it.userId == user && it.purpose != null } ?: missing()
        return receipt(payment)
    }

    fun linkId(authority: String): String? = payments.findByAuthority(authority)?.let { payment ->
        payment.orderId?.let { "order-$it" } ?: payment.purpose?.let { "payment-${payment.id}" }
    }

    private fun receipt(payment: PaymentEntity) = CheckoutReceipt(
        when (payment.status) {
            PaymentStatus.SUCCESS -> "PAID"
            PaymentStatus.FAILED -> "FAILED"
            PaymentStatus.PENDING -> "PENDING"
        }, payment.amount.longValueExact(), payment.refId,
        payment.orderId ?: payment.targetId?.toLongOrNull(),
        kind = payment.purpose ?: "CART", target = payment.targetId,
    )

    @Transactional
    fun settle(payment: PaymentEntity) {
        val updated = when (payment.purpose) {
            "WHOLESALE" -> db.update("""update wholesale_checkouts set paid_at=current_timestamp
                where rfq_id=? and buyer_id=? and paid_at is null and total=?""",
                UUID.fromString(payment.targetId), payment.userId, payment.amount.longValueExact())
            "CREDIT_FIRST" -> confirmCredit(payment)
            else -> 0
        }
        if (updated != 1) throw ConflictException("Payment target changed", "PAYMENT_TARGET_CHANGED")
    }

    private fun confirmCredit(payment: PaymentEntity): Int {
        val order = requireNotNull(payment.targetId).toLong()
        if (db.update("""update marketplace_orders set status='CONFIRMED'
                where id=? and customer_user_id=? and status='PENDING'""", order, payment.userId) != 1) return 0
        return db.update("""update credit_dues set paid_at=current_timestamp
            where order_id=? and sequence_no=1 and paid_at is null and amount * 10=?""",
            order, payment.amount.longValueExact())
    }

    private fun missing(): Nothing = throw NotFoundException("Receipt not found", "RECEIPT_NOT_FOUND")
}
