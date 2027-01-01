package com.kazemieh.rasteh.rfq.api

import com.kazemieh.rasteh.payment.application.PaymentService
import com.kazemieh.rasteh.rfq.application.RfqService
import com.kazemieh.rasteh.rfq.domain.RfqStatus
import com.kazemieh.rasteh.rfq.domain.RfqQuoteStatus
import com.kazemieh.rasteh.rfq.persistence.RfqRequestRepository
import com.kazemieh.rasteh.rfq.persistence.RfqQuoteRepository
import com.kazemieh.rasteh.shared.error.ConflictException
import com.kazemieh.rasteh.shared.error.NotFoundException
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime
import java.util.UUID

data class WholesaleQuote(
    val quantity: Int, val subtotal: Long, val shipping: Long, val total: Long, val validUntil: String,
)
data class ConfirmWholesaleQuote(val expected: WholesaleQuote, val invoiceDetails: String? = null)

@RestController
@RequestMapping("/api/v1/rfqs/{rfqId}/quotes/{quoteId}/checkout")
class WholesaleCheckoutController(private val checkout: WholesaleCheckout) {
    @GetMapping
    fun quote(@AuthenticationPrincipal p: UserPrincipal, @PathVariable rfqId: UUID, @PathVariable quoteId: UUID) =
        checkout.quote(p.id, rfqId, quoteId)

    @PostMapping
    fun pay(@AuthenticationPrincipal p: UserPrincipal, @PathVariable rfqId: UUID, @PathVariable quoteId: UUID,
        @RequestBody request: ConfirmWholesaleQuote) = checkout.start(p.id, rfqId, quoteId, request)
}

@Service
class WholesaleCheckout(
    private val rfqs: RfqRequestRepository,
    private val quotes: RfqQuoteRepository,
    private val rfqService: RfqService,
    private val payments: PaymentService,
    private val jdbc: JdbcTemplate,
) {
    @Transactional(readOnly = true)
    fun quote(user: Long, request: UUID, quote: UUID): WholesaleQuote =
        savedQuote(user, request, quote) ?: calculate(user, request, quote)

    private fun savedQuote(user: Long, id: UUID, quote: UUID): WholesaleQuote? = jdbc.query(
        """select quantity, subtotal, shipping, total, valid_until from wholesale_checkouts
            where rfq_id=? and quote_id=? and buyer_id=?""",
        org.springframework.jdbc.core.RowMapper { row, _ ->
            WholesaleQuote(row.getInt(1), row.getLong(2), row.getLong(3), row.getLong(4),
                row.getObject(5, OffsetDateTime::class.java).toString())
        },
        id, quote, user,
    ).singleOrNull()

    private fun calculate(user: Long, id: UUID, quote: UUID): WholesaleQuote {
        val rfq = rfqs.findById(id).orElse(null)?.takeIf { it.userId == user } ?: missing()
        val option = quotes.findById(quote).orElse(null)?.takeIf { it.rfqId == id } ?: missing()
        val now = OffsetDateTime.now()
        val deadline = minOf(rfq.expiresAt, option.validUntil)
        if (!deadline.isAfter(now) || !(rfq.status == RfqStatus.QUOTED && option.status == RfqQuoteStatus.SUBMITTED ||
                    rfq.status == RfqStatus.ACCEPTED && rfq.acceptedQuoteId == option.id)) changed()
        val subtotal = option.priceMinorUnits
        val total = Math.addExact(subtotal, option.shippingMinorUnits)
        if (subtotal <= 0 || total !in 1..9_999_999_999L) changed()
        return WholesaleQuote(rfq.quantity, subtotal, option.shippingMinorUnits, total, deadline.toString())
    }

    @Transactional
    fun start(user: Long, id: UUID, quote: UUID, input: ConfirmWholesaleQuote): com.kazemieh.rasteh.payment.application.CheckoutPaymentLink {
        val rfq = rfqs.findLockedById(id)?.takeIf { it.userId == user } ?: missing()
        val saved = savedQuote(user, id, quote)
        val current = saved ?: calculate(user, id, quote)
        if (current != input.expected) changed()
        val invoice = input.invoiceDetails?.trim()?.ifBlank { null }
        if (invoice != null && invoice.length !in 3..300) changed()
        if (saved != null) {
            if (invoice != null && jdbc.queryForList("""select rfq_id from wholesale_checkouts
                where rfq_id=? and invoice_details=?""", UUID::class.java, id, invoice).isEmpty()) changed()
            return payments.startCheckoutTarget(user, "WHOLESALE", id.toString(), saved.total)
        }
        if (rfq.status == RfqStatus.QUOTED) rfqService.acceptQuote(user, id, quote)
        jdbc.update("""insert into wholesale_checkouts
            (rfq_id,quote_id,buyer_id,quantity,subtotal,shipping,total,valid_until,invoice_details)
            values(?,?,?,?,?,?,?,?,?)""",
            id, quote, user, current.quantity, current.subtotal,
            current.shipping, current.total, OffsetDateTime.parse(current.validUntil), invoice)
        return payments.startCheckoutTarget(user, "WHOLESALE", id.toString(), current.total)
    }

    private fun changed(): Nothing = throw ConflictException("Wholesale quote is no longer available", "WHOLESALE_QUOTE_CHANGED")
    private fun missing(): Nothing = throw NotFoundException("Quote not found", "WHOLESALE_QUOTE_NOT_FOUND")
}
