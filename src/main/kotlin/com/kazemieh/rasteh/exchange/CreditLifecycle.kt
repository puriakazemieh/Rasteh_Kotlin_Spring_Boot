package com.kazemieh.rasteh.exchange

import com.kazemieh.rasteh.marketplace.order.entity.MarketplaceOrderEntity
import com.kazemieh.rasteh.wallet.application.WalletService
import com.kazemieh.rasteh.wallet.persistence.entity.TransactionType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.ZoneId

@Service
class CreditLifecycle(
    private val db: JdbcTemplate, private val wallet: WalletService,
) {
    fun awaitsGateway(orderId: Long): Boolean = db.queryForObject(
        "select count(*) from financed_orders where order_id=? and first_method in ('GATEWAY', 'GATEWAY_FULL')",
        Long::class.javaObjectType, orderId,
    ) == 1L

    // The caller holds the order write lock and has validated the cancellation transition.
    @Transactional
    fun cancel(order: MarketplaceOrderEntity) {
        val amount = db.queryForObject("""select coalesce(sum(amount),0) from credit_dues
            where order_id=? and paid_at is not null""", Long::class.javaObjectType, order.id) ?: 0
        if (amount == 0L) return
        wallet.addTransaction(requireNotNull(order.customer).id, amount.toBigDecimal(), TransactionType.REFUND,
            "بازگشت پیش‌پرداخت سفارش لغوشده", "credit-cancel:${order.id}")

    }

    @Scheduled(cron = "0 0 9 * * *", zone = "Asia/Tehran")
    @Transactional
    fun remind() {
        val tomorrow = LocalDate.now(ZoneId.of("Asia/Tehran")).plusDays(1)
        db.update("""with due as (
            update credit_dues d set reminded=true from financed_orders f join marketplace_orders o on f.order_id=o.id
            where d.order_id=f.order_id and o.status='COMPLETED' and d.paid_at is null and not d.reminded
            and d.due_date <= ? returning f.buyer_id, d.order_id,d.due_date)
            insert into notifications(user_id,title,body,read,created_at)
            select buyer_id, 'یادآوری قسط', 'سفارش ' || order_id || ' • سررسید ' || due_date, false,current_timestamp from due""",
            tomorrow)
    }
}
