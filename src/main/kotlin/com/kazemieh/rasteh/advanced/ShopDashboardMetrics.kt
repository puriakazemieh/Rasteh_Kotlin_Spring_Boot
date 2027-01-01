package com.kazemieh.rasteh.advanced

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class ShopDay(val date: String, val sales: Long, val visits: Long)

@Service
class ShopDashboardMetrics(private val db: JdbcTemplate) {
    private val zone = ZoneId.of("Asia/Tehran")

    fun visit(shopId: Long) {
        db.update("""insert into shop_daily_page_views (shop_id, visit_day, total) values (?, ?, 1)
            on conflict (shop_id, visit_day) do update set total = shop_daily_page_views.total + 1""",
            shopId, LocalDate.now(zone))
    }

    fun week(shopId: Long): List<ShopDay> {
        val today = LocalDate.now(zone)
        val first = today.minusDays(6)
        val start = first.atStartOfDay(zone).toOffsetDateTime().withOffsetSameInstant(ZoneOffset.UTC)
        val end = today.plusDays(1).atStartOfDay(zone).toOffsetDateTime().withOffsetSameInstant(ZoneOffset.UTC)
        val sales = db.query("""select (completed_at at time zone 'Asia/Tehran')::date as sale_day, sum(total_amount)
            from marketplace_orders where shop_id=? and status='COMPLETED' and completed_at>=? and completed_at<?
            group by sale_day""", { row, _ -> row.getObject(1, LocalDate::class.java) to row.getLong(2) }, shopId, start, end).toMap()
        val visits = db.query("""select visit_day, total from shop_daily_page_views
            where shop_id=? and visit_day between ? and ?""",
            { row, _ -> row.getObject(1, LocalDate::class.java) to row.getLong(2) }, shopId, first, today).toMap()
        return (0L..6L).map {
            val date = first.plusDays(it)
            ShopDay(date.toString(), sales[date] ?: 0L, visits[date] ?: 0L)
        }
    }
}
