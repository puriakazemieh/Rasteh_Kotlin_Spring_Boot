package com.kazemieh.rasteh.exchange

import com.kazemieh.rasteh.wallet.api.dto.WithdrawalRequest
import com.kazemieh.rasteh.wallet.application.WalletService
import com.kazemieh.rasteh.wallet.persistence.entity.TransactionType
import java.time.OffsetDateTime
import java.util.UUID
import com.kazemieh.rasteh.wallet.application.SellerPayoutReview
import org.springframework.transaction.annotation.Propagation
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

internal fun validSheba(value: String): Boolean {
    if (!value.matches(Regex("IR[0-9]{24}"))) return false
    return (value.drop(4) + "1827" + value.substring(2, 4)).fold(0) { remainder, digit ->
        (remainder * 10 + digit.digitToInt()) % 97
    } == 1
}

@Service
@Transactional
class Settlement(
    private val db: JdbcTemplate,
    private val wallet: WalletService,
    private val review: SellerPayoutReview,
    @org.springframework.beans.factory.annotation.Value("\${app.wallet.enabled:false}") private val walletEnabled: Boolean,
) {
    fun mine(actor: Long) = db.queryForList(
        "select id from shops where owner_user_id=? and status='APPROVED' order by id",
        Long::class.javaObjectType, actor,
    ).map { balance(actor, it) }

    private fun balance(actor: Long, shop: Long): SellerBalance {
        val names = db.queryForList("select name from shops where id=? and owner_user_id=? and status='APPROVED'",
            String::class.java, shop, actor)
        allowed(names.size == 1)
        val payments = db.query("""select distinct w.id,w.amount,w.status,w.iban,w.admin_note,p.status,p.bank_name,p.checked_at,
            (p.verified_phone is null or p.verified_phone=u.phone) identity_current
            from financed_orders f join marketplace_orders o on o.id=f.order_id
            join withdrawal_requests w on w.id=f.withdrawal_id
            join users u on u.id=w.user_id
            left join seller_payout_ownership p on p.withdrawal_id=w.id where o.shop_id=? and f.seller_id=?
            order by w.id desc""", RowMapper { r, _ ->
            val status = r.getString(3)
            val verifiedAt = r.getObject(8, OffsetDateTime::class.java)
            val stored = r.getString(6) ?: "UNCHECKED"
            val ownership = if (status in setOf("PENDING", "APPROVED") && stored == "VERIFIED" &&
                (verifiedAt?.isAfter(OffsetDateTime.now().minusHours(24)) != true || !r.getBoolean(9))
            ) "EXPIRED" else stored
            CashOut(r.getLong(1), r.getLong(2), status, r.getString(4).takeLast(4), r.getString(5),
                ownership, r.getString(7), review.sellerVerificationEnabled && status in setOf("PENDING", "APPROVED"))
        }, shop, actor)
        var gross = 0L
        var pending = 0L
        var fee = 0L
        val ready = mutableListOf<Long>()
        db.query("""select o.id,o.total_amount,f.fee_bps,o.status,
             (select sum(d.amount) from credit_dues d where d.order_id=o.id and d.paid_at is not null) collected
             from financed_orders f join marketplace_orders o on o.id=f.order_id
             where o.shop_id=? and f.seller_id=? and o.status<>'CANCELLED'
             and f.withdrawal_id is null order by o.id""", org.springframework.jdbc.core.RowCallbackHandler { r ->
            val total = r.getLong(2)
            if (r.getString(4) == "COMPLETED" && r.getLong(5) == total) {
                ready.add(r.getLong(1))
                gross += total
                fee += total * r.getInt(3) / 10_000
            } else pending += total
        }, shop, actor)
        return SellerBalance(shop, names.single(), gross, fee, pending, gross - fee, ready, payments, walletEnabled)
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun verifyOwnership(actor: Long, shop: Long, id: Long, session: UUID?, req: VerifyPayoutOwnership): SellerBalance {
        review.verifyAsSeller(id, shop, actor, session, req.nationalCode)
        return balance(actor, shop)
    }

    fun request(actor: Long, shop: Long, req: Payout): SellerBalance {
        val iban = req.iban.trim().uppercase()
        valid(validSheba(iban))
        allowed(db.queryForList("select id from shops where id=? and owner_user_id=? for update",
            Long::class.javaObjectType, shop, actor).size == 1)
        val current = balance(actor, shop)
        valid(current.canWithdraw && current.net > 0 && current.net == req.expectedNet && current.orders == req.orders)
        val amount = req.amount ?: current.net
        valid(amount in 1..minOf(current.net, 9_999_999_999L))
        // Post both legs in this transaction. The existing rejection path refunds the held amount to the wallet.
        wallet.addTransaction(actor, current.net.toBigDecimal(), TransactionType.ADJUSTMENT, "فروش وصول‌شده پس از کارمزد", "sales:$shop:${req.orders.first()}")
        val withdrawal = wallet.requestWithdrawal(actor, WithdrawalRequest(amount.toBigDecimal(), iban))
        for (id in current.orders) {
            valid(db.update("""update financed_orders set withdrawal_id=?
                where order_id=? and seller_id=? and withdrawal_id is null""", withdrawal.id, id, actor) == 1)
        }
        return balance(actor, shop)
    }
}
