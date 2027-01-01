package com.kazemieh.rasteh.search.persistence

import com.kazemieh.rasteh.canonical.domain.SaleMode
import com.kazemieh.rasteh.search.domain.PersianTextNormalizer
import com.kazemieh.rasteh.search.domain.SearchRequest
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

data class ProductSearchRow(
    val offerId: UUID,
    val productId: UUID,
    val title: String,
    val normalizedTitle: String,
    val shopLocationId: UUID,
    val shopName: String,
    val saleMode: SaleMode,
    val priceMinorUnits: Long?,
    val currency: String,
    val onHand: Int,
    val reserved: Int,
    val stale: Boolean,
    val lastConfirmedAt: OffsetDateTime?,
    val lat: Double?,
    val lng: Double?,
)

data class ShopSearchRow(
    val shopLocationId: UUID,
    val name: String,
    val normalizedName: String,
    val lat: Double?,
    val lng: Double?,
    val legacyShopId: Long? = null,
)

/**
 * Push-down SQL search repository using normalized columns, city/cluster/mode/price/freshness
 * filters and bounded result sets instead of loading whole tables into memory.
 */
@Repository
class SearchQueryRepository(
    private val jdbc: NamedParameterJdbcTemplate,
) {
    fun findProductCandidates(request: SearchRequest, expandedQuery: String, limit: Int = 200): List<ProductSearchRow> {
        val params = MapSqlParameterSource()
        val where = mutableListOf("o.active = TRUE")

        val tokens = PersianTextNormalizer.tokenize(expandedQuery)
        if (tokens.isNotEmpty()) {
            val tokenClauses = tokens.mapIndexed { idx, token ->
                params.addValue("pt$idx", "%$token%")
                "COALESCE(p.normalized_title, lower(p.title)) LIKE :pt$idx"
            }
            where.add("(${tokenClauses.joinToString(" OR ")})")
        }
        request.cityId?.let {
            params.addValue("cityId", it)
            where.add("s.city_id = :cityId")
        }
        request.clusterId?.let { raw ->
            runCatching { UUID.fromString(raw) }.getOrNull()?.let { uuid ->
                params.addValue("clusterId", uuid)
                where.add("s.cluster_id = :clusterId")
            }
        }
        request.mode?.let {
            params.addValue("mode", it.name)
            where.add("o.sale_mode = :mode")
        }
        if (request.freshOnly) {
            where.add("o.stale = FALSE")
        }
        request.minPriceMinorUnits?.let {
            params.addValue("minPrice", it)
            where.add("o.price_minor_units >= :minPrice")
        }
        request.maxPriceMinorUnits?.let {
            params.addValue("maxPrice", it)
            where.add("o.price_minor_units <= :maxPrice")
        }
        params.addValue("limit", limit.coerceIn(1, 500))

        val sql = """
            SELECT
                o.id AS offer_id,
                p.id AS product_id,
                p.title AS title,
                COALESCE(p.normalized_title, lower(p.title)) AS normalized_title,
                s.id AS shop_location_id,
                s.name AS shop_name,
                o.sale_mode AS sale_mode,
                o.price_minor_units AS price_minor_units,
                o.currency AS currency,
                o.on_hand AS on_hand,
                o.reserved AS reserved,
                o.stale AS stale,
                o.last_confirmed_at AS last_confirmed_at,
                s.lat AS lat,
                s.lng AS lng
            FROM shop_offers o
            JOIN canonical_products p ON p.id = o.product_id
            JOIN shop_locations_v1 s ON s.id = o.shop_location_id
            WHERE ${where.joinToString(" AND ")}
            ORDER BY o.stale ASC, o.updated_at DESC
            LIMIT :limit
        """.trimIndent()

        return jdbc.query(sql, params) { rs, _ ->
            ProductSearchRow(
                offerId = UUID.fromString(rs.getString("offer_id")),
                productId = UUID.fromString(rs.getString("product_id")),
                title = rs.getString("title"),
                normalizedTitle = rs.getString("normalized_title"),
                shopLocationId = UUID.fromString(rs.getString("shop_location_id")),
                shopName = rs.getString("shop_name"),
                saleMode = SaleMode.valueOf(rs.getString("sale_mode")),
                priceMinorUnits = rs.getObject("price_minor_units")?.let { (it as Number).toLong() },
                currency = rs.getString("currency"),
                onHand = rs.getInt("on_hand"),
                reserved = rs.getInt("reserved"),
                stale = rs.getBoolean("stale"),
                lastConfirmedAt = rs.getObject("last_confirmed_at", OffsetDateTime::class.java),
                lat = rs.getObject("lat")?.let { (it as Number).toDouble() },
                lng = rs.getObject("lng")?.let { (it as Number).toDouble() },
            )
        }
    }

    fun findShopCandidates(request: SearchRequest, expandedQuery: String, limit: Int = 200): List<ShopSearchRow> {
        val params = MapSqlParameterSource()
        val where = mutableListOf("(legacy.id is null or legacy.status = 'APPROVED')")

        val tokens = PersianTextNormalizer.tokenize(expandedQuery)
        if (tokens.isNotEmpty()) {
            val tokenClauses = tokens.mapIndexed { idx, token ->
                params.addValue("st$idx", "%$token%")
                "COALESCE(s.normalized_name, lower(s.name)) LIKE :st$idx"
            }
            where.add("(${tokenClauses.joinToString(" OR ")})")
        }
        request.cityId?.let {
            params.addValue("cityId", it)
            where.add("s.city_id = :cityId")
        }
        request.clusterId?.let { raw ->
            runCatching { UUID.fromString(raw) }.getOrNull()?.let { uuid ->
                params.addValue("clusterId", uuid)
                where.add("s.cluster_id = :clusterId")
            }
        }
        params.addValue("limit", limit.coerceIn(1, 500))

        val sql = """
            SELECT
                s.id AS shop_location_id,
                legacy.id AS legacy_shop_id,
                s.name AS name,
                COALESCE(s.normalized_name, lower(s.name)) AS normalized_name,
                s.lat AS lat,
                s.lng AS lng
            FROM shop_locations_v1 s
            LEFT JOIN shops legacy ON legacy.id = s.external_shop_id
            WHERE ${where.joinToString(" AND ")}
            ORDER BY s.created_at DESC
            LIMIT :limit
        """.trimIndent()

        return jdbc.query(sql, params) { rs, _ ->
            ShopSearchRow(
                shopLocationId = UUID.fromString(rs.getString("shop_location_id")),
                name = rs.getString("name"),
                normalizedName = rs.getString("normalized_name"),
                legacyShopId = rs.getObject("legacy_shop_id")?.let { (it as Number).toLong() },
                lat = rs.getObject("lat")?.let { (it as Number).toDouble() },
                lng = rs.getObject("lng")?.let { (it as Number).toDouble() },
            )
        }
    }
}
