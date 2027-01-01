package com.kazemieh.rasteh.discount.application

import com.kazemieh.rasteh.discount.persistence.DiscountRepository
import com.kazemieh.rasteh.shared.error.ConflictException
import com.kazemieh.rasteh.shared.error.NotFoundException
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.*
import java.math.BigDecimal
import java.time.OffsetDateTime

data class CustomerDiscount(
    val id: Long, val code: String?, val type: String, val value: BigDecimal,
    val minOrderRial: BigDecimal?, val maxDiscountRial: BigDecimal?,
    val startsAt: OffsetDateTime?, val endsAt: OffsetDateTime?, val status: String,
)

@Service
class CustomerDiscounts(private val discounts: DiscountRepository, private val jdbc: JdbcTemplate) {
    private val select = """select d.*, c.user_id is not null as claimed
        from discounts d left join discount_claims c on c.discount_id = d.id and c.user_id = ?"""

    private fun mapper(now: OffsetDateTime) = RowMapper { row, _ ->
        val claimed = row.getBoolean("claimed")
        val start = row.getObject("start_date", OffsetDateTime::class.java)
        val end = row.getObject("end_date", OffsetDateTime::class.java)
        val limit = row.getObject("usage_limit", Int::class.javaObjectType)
        val status = when {
            end != null && !end.isAfter(now) -> "EXPIRED"
            !row.getBoolean("is_active") || (limit != null && row.getInt("usage_count") >= limit) -> "UNAVAILABLE"
            start?.isAfter(now) == true -> "UPCOMING"
            claimed -> "CLAIMED"
            else -> "AVAILABLE"
        }
        CustomerDiscount(row.getLong("id"), row.getString("code").takeIf { claimed }, row.getString("type"),
            row.getBigDecimal("value"), row.getBigDecimal("min_order_amount"), row.getBigDecimal("max_discount_amount"),
            start, end, status)
    }

    @Transactional(readOnly = true)
    fun list(user: Long): List<CustomerDiscount> = jdbc.query(
        """$select where c.user_id is not null or (d.discoverable and d.is_active
            and (d.end_date is null or d.end_date > current_timestamp))
            order by d.end_date asc nulls last, d.id desc""", mapper(OffsetDateTime.now()), user,
    )

    @Transactional
    fun claim(user: Long, id: Long): CustomerDiscount {
        val discount = discounts.lockForCheckout(id) ?: throw notFound()
        val mapper = mapper(OffsetDateTime.now())
        val query = "$select where d.id = ?"
        val current = jdbc.query(query, mapper, user, id).single()
        if (current.code != null) return current
        if (!discount.discoverable) throw notFound()
        if (current.status != "AVAILABLE") {
            throw ConflictException("Discount cannot be claimed now", "DISCOUNT_UNAVAILABLE")
        }
        jdbc.update("insert into discount_claims(discount_id, user_id) values (?, ?) on conflict do nothing", id, user)
        return jdbc.query(query, mapper, user, id).single()
    }

    private fun notFound() = NotFoundException("Discount not found", "CUSTOMER_DISCOUNT_NOT_FOUND")
}

@RestController
@RequestMapping("/api/customer/discounts")
class CustomerDiscountController(private val discounts: CustomerDiscounts) {
    @GetMapping
    fun list(@AuthenticationPrincipal user: UserPrincipal) = discounts.list(user.id)

    @PostMapping("/{id}/claim")
    fun claim(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: Long) = discounts.claim(user.id, id)
}
