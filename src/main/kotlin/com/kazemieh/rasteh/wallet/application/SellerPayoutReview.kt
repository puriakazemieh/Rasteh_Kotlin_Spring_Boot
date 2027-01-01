package com.kazemieh.rasteh.wallet.application

import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.shared.error.ConflictException
import com.kazemieh.rasteh.wallet.api.dto.PayoutCase
import com.kazemieh.rasteh.wallet.api.dto.PayoutChecks
import com.kazemieh.rasteh.shared.error.NotFoundException
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.util.Locale
import java.util.UUID
import com.kazemieh.rasteh.shared.error.ApiException
import org.springframework.http.HttpStatus

@Service
class SellerPayoutReview(
    private val jdbc: NamedParameterJdbcTemplate,
    private val gateway: PayoutOwnershipGateway,
    private val direct: ApiIrPayoutOwnership,
    private val transactions: TransactionTemplate,
) {
    val sellerVerificationEnabled: Boolean get() = direct.enabled

    fun checks(ids: Collection<Long>): Map<Long, PayoutChecks> {
        if (ids.isEmpty()) return emptyMap()
        val params = mapOf("ids" to ids)
        val cases = jdbc.query(
            """select f.withdrawal_id, c.id, c.order_id, c.reason
                from seller_payout_cases c join financed_orders f on f.order_id=c.order_id
                where f.withdrawal_id in (:ids) and c.closed_at is null order by c.id""", params,
        ) { row, _ ->
            row.getLong("withdrawal_id") to PayoutCase(row.getLong("id"), row.getLong("order_id"), row.getString("reason"))
        }.groupBy({ it.first }, { it.second })
        val expiry = OffsetDateTime.now().minusHours(24)
        return jdbc.query(
            """with source_orders as (
                   select f.withdrawal_id, min(f.order_id) first_order, min(o.shop_id) shop_id,
                     count(distinct o.shop_id) shops, count(distinct f.seller_id) sellers, min(f.seller_id) seller_id,
                     sum(case when o.status='COMPLETED' and o.total_amount =
                         (select sum(d.amount) from credit_dues d where d.order_id=o.id and d.paid_at is not null)
                         then o.total_amount - trunc(o.total_amount * f.fee_bps / 10000) else 0 end) eligible_net,
                     sum(case when o.status='COMPLETED' and o.total_amount =
                         (select sum(d.amount) from credit_dues d where d.order_id=o.id and d.paid_at is not null)
                         then 0 else 1 end) ineligible
                   from financed_orders f join marketplace_orders o on o.id=f.order_id
                   where f.withdrawal_id in (:ids) group by f.withdrawal_id
               )
               select w.id, w.status, w.amount, source.eligible_net, source.ineligible,
                 case when source.shops=1 and source.sellers=1 and source.seller_id=w.user_id then 1 else 0 end valid_source,
                 own.status ownership, own.bank_name, own.checked_at, receipt.reference,
                 (own.verified_phone is null or own.verified_phone=owner.phone) as identity_current,
                 (select coalesce(sum(-t.amount),0) from wallet_transactions t
                    where t.wallet_id=wallet.id and t.type='WITHDRAWAL' and t.reference_id=cast(w.id as varchar)
                    and t.amount<0) reserved,
                 (select count(*) from wallet_transactions t where t.wallet_id=wallet.id
                    and t.type='WITHDRAWAL' and t.reference_id=cast(w.id as varchar)) holds,
                 (select count(*) from wallet_transactions t where t.wallet_id=wallet.id
                    and t.type='ADJUSTMENT' and t.reference_id=concat('sales:',source.shop_id,':',source.first_order)) sale_credits,
                 (select coalesce(sum(t.amount),0) from wallet_transactions t where t.wallet_id=wallet.id
                    and t.type='ADJUSTMENT' and t.reference_id=concat('sales:',source.shop_id,':',source.first_order)) credited,
                 (select count(*) from wallet_transactions t where t.wallet_id=wallet.id
                    and t.type='REFUND' and t.reference_id=cast(w.id as varchar)) refunds
               from source_orders source join withdrawal_requests w on w.id=source.withdrawal_id
               join users owner on owner.id=w.user_id
               left join wallets wallet on wallet.user_id=w.user_id
               left join seller_payout_ownership own on own.withdrawal_id=w.id
               left join seller_payout_receipts receipt on receipt.withdrawal_id=w.id""", params,
        ) { row, _ ->
            val id = row.getLong("id")
            val amount = row.getBigDecimal("amount")
            val reserved = row.getBigDecimal("reserved")
            val eligible = row.getBigDecimal("eligible_net")
            val checkedAt = row.getObject("checked_at", OffsetDateTime::class.java)
            val stored = row.getString("ownership")?.let(PayoutOwnershipStatus::valueOf) ?: PayoutOwnershipStatus.UNCHECKED
            val active = row.getString("status") in setOf("PENDING", "APPROVED")
            val ownership = if (active && stored == PayoutOwnershipStatus.VERIFIED &&
                (checkedAt?.isAfter(expiry) != true || !row.getBoolean("identity_current"))) {
                PayoutOwnershipStatus.EXPIRED
            } else stored
            id to PayoutChecks(
                ownership, row.getString("bank_name"), checkedAt,
                (amount - minOf(reserved, eligible, row.getBigDecimal("credited"))).max(BigDecimal.ZERO),
                reserved.compareTo(amount) == 0 && row.getLong("holds") == 1L &&
                    row.getLong("sale_credits") == 1L && row.getBigDecimal("credited").compareTo(eligible) == 0 &&
                    row.getInt("valid_source") == 1 && row.getLong("ineligible") == 0L &&
                    (!active || row.getLong("refunds") == 0L),
                cases[id].orEmpty(), row.getString("reference"), direct.enabled,
            )
        }.toMap()
    }

    fun refreshOwnership(id: Long, actor: Long) {
        if (direct.enabled) throw ConflictException("The seller must request bank verification", "PAYOUT_SELLER_VERIFICATION_REQUIRED")
        val target = jdbc.query(
            """select w.user_id,w.iban from withdrawal_requests w where w.id=:id
                and w.status in ('PENDING','APPROVED')
                and exists(select 1 from financed_orders where withdrawal_id=w.id)""", mapOf("id" to id),
        ) { row, _ -> row.getLong("user_id") to row.getString("iban") }.singleOrNull() ?: inactive()
        val started = OffsetDateTime.now()
        val result = gateway.verify(target.first, target.second)
        transactions.executeWithoutResult {
            lockPayout(id)
            recordOwnership(id, actor, started, result)
        }
    }

    fun verifyAsSeller(id: Long, shop: Long, actor: Long, session: UUID?, nationalCode: String) {
        if (!direct.enabled) throw ApiException("Bank verification unavailable", "PAYOUT_VERIFICATION_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE)
        if (!nationalCode.matches(Regex("[0-9]{10}")) || nationalCode.toSet().size == 1) {
            throw BadRequestException("Invalid national code", "INVALID_PAYOUT_NATIONAL_CODE")
        }
        val started = OffsetDateTime.now()
        val target = requireNotNull(transactions.execute {
            val iban = sellerIban(id, shop, actor)
            val phone = verifiedPhone(actor, session)
            lockPayout(id)
            val reserved = jdbc.update(
                """insert into seller_payout_inquiry_throttle(user_id,started_at) values(:actor,:time)
                    on conflict(user_id) do update set started_at=excluded.started_at
                    where seller_payout_inquiry_throttle.started_at <= :cooldown""",
                mapOf("actor" to actor, "time" to started, "cooldown" to started.minusSeconds(60)),
            )
            if (reserved != 1) throw ApiException("Wait before retrying bank verification", "PAYOUT_VERIFICATION_COOLDOWN", HttpStatus.TOO_MANY_REQUESTS)
            iban to phone
        })
        val result = direct.verify(target.second, nationalCode, target.first)
        transactions.executeWithoutResult {
            lockPayout(id)
            if (sellerIban(id, shop, actor) != target.first || verifiedPhone(actor, session) != target.second) inactive()
            recordOwnership(id, actor, started, result, target.second)
        }
    }

    private fun sellerIban(id: Long, shop: Long, actor: Long): String =
        jdbc.queryForList(
            """select w.iban from withdrawal_requests w join shops s on s.id=:shop
                where w.id=:id and w.user_id=:actor and s.owner_user_id=:actor and s.status='APPROVED'
                and exists(select 1 from financed_orders f join marketplace_orders o on o.id=f.order_id
                    where f.withdrawal_id=w.id and f.seller_id=:actor and o.shop_id=s.id)""",
            mapOf("id" to id, "shop" to shop, "actor" to actor), String::class.java,
        ).singleOrNull() ?: throw NotFoundException("Settlement not found", "PAYOUT_NOT_FOUND")

    private fun verifiedPhone(actor: Long, session: UUID?): String =
        session?.let {
            jdbc.queryForList(
                """select u.phone from users u
                    where u.id=:actor and u.is_active=true and exists(
                        select 1 from refresh_tokens t where t.user_id=u.id and t.session_id=:session
                        and t.otp_verified_phone=u.phone and t.revoked_at is null and t.expires_at>current_timestamp
                        and t.session_started_at>:recent)""",
                mapOf("actor" to actor, "session" to it, "recent" to OffsetDateTime.now().minusMinutes(15)),
                String::class.java,
            ).singleOrNull()?.takeIf { phone -> phone.matches(Regex("09[0-9]{9}")) }
        } ?: throw ConflictException("Sign in with an SMS code before bank verification", "PAYOUT_PHONE_OTP_REQUIRED")

    private fun recordOwnership(id: Long, actor: Long, started: OffsetDateTime, result: PayoutOwnershipResult, phone: String? = null) {
        val verifiedResult = result.takeIf {
            it.status in setOf(PayoutOwnershipStatus.VERIFIED, PayoutOwnershipStatus.MISMATCH, PayoutOwnershipStatus.IDENTITY_MISMATCH) && !it.reference.isNullOrBlank()
        } ?: PayoutOwnershipResult(PayoutOwnershipStatus.UNAVAILABLE)
        jdbc.update(
            """insert into seller_payout_ownership(withdrawal_id,status,bank_name,provider_reference,checked_at,checked_by,verified_phone)
                values(:id,:status,:bank,:reference,:time,:actor,:phone)
                on conflict(withdrawal_id) do update set status=excluded.status, bank_name=excluded.bank_name,
                    provider_reference=excluded.provider_reference,checked_at=excluded.checked_at,
                    checked_by=excluded.checked_by,verified_phone=excluded.verified_phone
                where seller_payout_ownership.checked_at < excluded.checked_at""",
            mapOf("id" to id, "status" to verifiedResult.status.name, "bank" to verifiedResult.bankName,
                "reference" to verifiedResult.reference, "time" to started, "actor" to actor, "phone" to phone),
        )
    }

    fun openCase(id: Long, actor: Long, orderId: Long, reason: String) {
        lockPayout(id)
        val inserted = jdbc.update(
            """insert into seller_payout_cases(order_id,opened_by,reason)
                select order_id,:actor,:reason from financed_orders where order_id=:order and withdrawal_id=:id""",
            mapOf("id" to id, "actor" to actor, "order" to orderId, "reason" to caseText(reason)),
        )
        if (inserted != 1) throw NotFoundException("Settlement order not found", "PAYOUT_ORDER_NOT_FOUND")
    }

    fun closeCase(id: Long, actor: Long, caseId: Long, resolution: String) {
        lockPayout(id, activeOnly = false)
        val updated = jdbc.update(
            """update seller_payout_cases set closed_at=current_timestamp,closed_by=:actor,resolution=:resolution
                where id=:case and closed_at is null
                and order_id in (select order_id from financed_orders where withdrawal_id=:id)""",
            mapOf("id" to id, "actor" to actor, "case" to caseId, "resolution" to caseText(resolution)),
        )
        if (updated != 1) throw NotFoundException("Open settlement case not found", "PAYOUT_CASE_NOT_FOUND")
    }

    fun requireClear(checks: PayoutChecks) {
        if (checks.ownership != PayoutOwnershipStatus.VERIFIED) {
            throw ConflictException("Bank ownership verification required", "PAYOUT_OWNERSHIP_REQUIRED")
        }
        if (!checks.ledgerConsistent || checks.ledgerShortfall.signum() > 0) {
            throw ConflictException("Settlement ledger does not cover withdrawal", "PAYOUT_LEDGER_BLOCKED")
        }
        if (checks.openCases.isNotEmpty()) {
            throw ConflictException("Settlement has open cases", "PAYOUT_CASE_OPEN")
        }
    }

    fun receiptReference(input: String?): String =
        input?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.matches(Regex("[A-Z0-9][A-Z0-9/._-]{0,79}")) }
            ?: throw BadRequestException("Valid bank receipt reference required", "PAYOUT_RECEIPT_REQUIRED")

    fun recordReceipt(id: Long, actor: Long, reference: String) {
        val inserted = jdbc.update(
            """insert into seller_payout_receipts(withdrawal_id,reference,recorded_by) values(:id,:ref,:actor)
                on conflict do nothing""",
            mapOf("id" to id, "ref" to reference, "actor" to actor),
        )
        if (inserted != 1) throw ConflictException("Bank receipt reference already recorded", "PAYOUT_DUPLICATE_RECEIPT")
    }

    private fun lockPayout(id: Long, activeOnly: Boolean = true) {
        val request = jdbc.queryForList(
            """select w.id from withdrawal_requests w where w.id=:id
                and (not :activeOnly or w.status in ('PENDING','APPROVED'))
                and exists(select 1 from financed_orders where withdrawal_id=w.id) for update""",
            mapOf("id" to id, "activeOnly" to activeOnly), Long::class.javaObjectType,
        )
        if (request.isEmpty()) inactive()
    }

    private fun caseText(value: String) = value.trim().takeIf { it.length in 1..500 }
        ?: throw BadRequestException("Case text is required (1–500 characters)", "INVALID_PAYOUT_CASE")

    private fun inactive(): Nothing = throw ConflictException("No active seller settlement", "PAYOUT_INACTIVE")
}
