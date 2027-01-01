package com.kazemieh.rasteh.discovery.application

import com.kazemieh.rasteh.search.domain.PersianTextNormalizer
import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.shared.error.NotFoundException
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

data class NeighborhoodItem(val id: UUID, val name: String, val cityId: Long, val city: String)
data class NeighborhoodPage(val items: List<NeighborhoodItem>, val nextOffset: Int?)
data class MarketRouteStep(val title: String, val instruction: String, val distanceMeters: Int? = null)
data class MarketRoute(val source: String, val steps: List<MarketRouteStep>)

@Service
class MarketReferenceService(private val db: NamedParameterJdbcTemplate) {
    private val neighborhoodRow = RowMapper { row, _ ->
        NeighborhoodItem(row.getObject("id", UUID::class.java), row.getString("name"),
            row.getLong("city_id"), row.getString("city"))
    }

    @Transactional(readOnly = true)
    fun neighborhoods(cityId: Long?, query: String, offset: Int, size: Int): NeighborhoodPage {
        if (offset < 0 || size !in 1..60 || query.length > 120) throw invalid()
        val byCity = if (cityId == null) "" else "and n.city_id = :city"
        val rows = db.query(
            """select n.id,n.name,n.city_id,c.name city from neighborhoods n join cities c on c.id=n.city_id
                where c.is_active $byCity and (
                    position(:query in n.normalized_name)>0 or
                    position(:query in translate(c.name, 'كيى', 'کیی'))>0
                ) order by n.normalized_name,n.id limit :limit offset :offset""",
            mapOf("city" to cityId, "query" to PersianTextNormalizer.normalize(query), "limit" to size + 1, "offset" to offset),
            neighborhoodRow,
        )
        return NeighborhoodPage(rows.take(size), (offset + size).takeIf { rows.size > size })
    }

    @Transactional
    fun addNeighborhood(cityId: Long, name: String): NeighborhoodItem {
        val trimmed = name.trim()
        val normalized = PersianTextNormalizer.normalize(trimmed)
        if (trimmed.length !in 1..120 || normalized.isBlank()) throw invalid()
        val args = mapOf("id" to UUID.randomUUID(), "city" to cityId, "name" to trimmed, "normalized" to normalized)
        db.update("""insert into neighborhoods(id,city_id,name,normalized_name)
            select :id,id,:name,:normalized from cities where id=:city and is_active
            on conflict (city_id,normalized_name) do nothing""", args)
        return db.query("""select n.id,n.name,n.city_id,c.name city from neighborhoods n join cities c on c.id=n.city_id
            where c.is_active and c.id=:city and n.normalized_name=:normalized""", args, neighborhoodRow)
            .singleOrNull() ?: throw NotFoundException("City not found", "CITY_NOT_FOUND")
    }

    @Transactional(readOnly = true)
    fun route(location: Long, shop: Long): MarketRoute {
        val ids = mapOf("location" to location, "shop" to shop)
        val count = db.queryForObject("select count(*) from shops where id=:shop and location_id=:location and status='APPROVED'",
            ids, Int::class.javaObjectType)
        if (count != 1) throw NotFoundException("Destination not found in market", "MARKET_DESTINATION_NOT_FOUND")
        val manual = db.query("select * from market_route_steps where shop_id=:shop order by ordinal", ids) { row, _ ->
            MarketRouteStep(row.getString("title"), row.getString("instruction"),
                row.getObject("distance_meters", Int::class.javaObjectType))
        }
        if (manual.isNotEmpty()) return MarketRoute("PUBLISHED", manual)
        // The older indoor directory links the physical location ID and the public shop ID.
        val directory = db.query("""select u.floor_number,u.corridor_name_fa,u.unit_number,
                u.nearest_entrance_fa,u.notes_fa,b.name_fa
            from indoor_unit_locations u join indoor_buildings b on b.id=u.building_id
            where u.shop_location_id=:shop and b.cluster_id=:location""", ids) { row, _ ->
            if (row.getString("nearest_entrance_fa").isBlank()) emptyList()
            else buildList {
                add(MarketRouteStep("ورودی", row.getString("nearest_entrance_fa") + " · " + row.getString("name_fa")))
                add(MarketRouteStep("طبقه", row.getInt("floor_number").toString()))
                row.getString("corridor_name_fa").takeIf { it.isNotBlank() }?.let { add(MarketRouteStep("راهرو", it)) }
                add(MarketRouteStep("واحد", row.getString("unit_number")))
                row.getString("notes_fa").takeIf { it.isNotBlank() }?.let { add(MarketRouteStep("راهنمای بازار", it)) }
            }
        }.singleOrNull().orEmpty()
        return MarketRoute(if (directory.isEmpty()) "UNAVAILABLE" else "DIRECTORY", directory)
    }

    @Transactional
    fun publishRoute(shop: Long, steps: List<MarketRouteStep>) {
        if (steps.size > 30 || steps.any { it.title.trim().length !in 1..120 ||
                it.instruction.trim().length !in 1..420 || (it.distanceMeters ?: 0) !in 0..10000 }) throw invalid()
        val args = mapOf("shop" to shop)
        val exists = db.query("select id from shops where id=:shop and location_id is not null for update", args) { r, _ -> r.getLong(1) }
        if (exists.isEmpty()) throw NotFoundException("Destination not found", "MARKET_DESTINATION_NOT_FOUND")
        db.update("delete from market_route_steps where shop_id=:shop", args)
        steps.forEachIndexed { index, step ->
            db.update("""insert into market_route_steps(shop_id,ordinal,title,instruction,distance_meters)
                values(:shop,:ordinal,:title,:instruction,:distance)""",
                mapOf("shop" to shop, "ordinal" to index + 1, "title" to step.title.trim(),
                    "instruction" to step.instruction.trim(), "distance" to step.distanceMeters))
        }
    }

    @Transactional(readOnly = true)
    fun localOffers(city: Long?, cluster: UUID?, neighborhood: UUID?, point: MarketPoint?, radiusKm: Int, page: Int, size: Int): List<LocalFeedItem> {
        if (radiusKm !in 1..50 || size !in 1..50 || page !in 0..500) throw invalid()
        val filters = mutableListOf("o.active", "not o.stale", "(legacy.id is null or legacy.status = 'APPROVED')")
        val args = mutableMapOf<String, Any>("size" to size, "offset" to page * size)
        if (city != null) { filters += "s.city_id=:city"; args["city"] = city }
        if (cluster != null) { filters += "s.cluster_id=:cluster"; args["cluster"] = cluster }
        if (neighborhood != null) { filters += "g.neighborhood_id=:neighborhood"; args["neighborhood"] = neighborhood }
        val distance = if (point == null) "cast(null as double precision)" else {
            filters += "s.lat between -90 and 90 and s.lng between -180 and 180"
            args["lat"] = point.lat
            args["lng"] = point.lng
            args["radius"] = radiusKm * 1000
            """6371000 * acos(least(1, greatest(-1, cos(radians(:lat))*cos(radians(s.lat))*
                cos(radians(s.lng)-radians(:lng)) + sin(radians(:lat))*sin(radians(s.lat)))))"""
        }
        val outer = if (point == null) "" else "where distance <= :radius"
        return db.query("""select * from (
                select o.id offer_id,p.id product_id,p.title,s.id shop_location_id,s.name,o.sale_mode,
                    o.price_minor_units,o.currency,greatest(o.on_hand-o.reserved,0) available,o.updated_at,$distance distance
                from shop_offers o join canonical_products p on p.id=o.product_id
                join shop_locations_v1 s on s.id=o.shop_location_id left join geo_clusters g on g.id=s.cluster_id
                left join shops legacy on legacy.id=s.external_shop_id
                where ${filters.joinToString(" and ")}
            ) candidates $outer order by distance nulls last, updated_at desc, offer_id limit :size offset :offset""",
            args) { row, _ ->
            LocalFeedItem("offer:${row.getString("offer_id")}", "product:${row.getString("product_id")}", row.getString("title"),
                "shop-location:${row.getString("shop_location_id")}", row.getString("name"), row.getString("sale_mode"),
                row.getObject("price_minor_units", Long::class.javaObjectType), row.getString("currency"), row.getInt("available"),
                (row.getObject("distance") as? Number)?.toInt())
        }
    }

    private fun invalid() = BadRequestException("Invalid market reference data", "MARKET_REFERENCE_INVALID")
}

data class MarketPoint(val lat: Double, val lng: Double) {
    fun distanceMeters(other: MarketPoint): Int {
        val a = Math.toRadians(lat)
        val b = Math.toRadians(other.lat)
        val dLat = (a - b) / 2
        val dLng = Math.toRadians(lng - other.lng) / 2
        val h = kotlin.math.sin(dLat).let { it * it } +
            kotlin.math.cos(a) * kotlin.math.cos(b) * kotlin.math.sin(dLng).let { it * it }
        return (12_742_000 * kotlin.math.asin(kotlin.math.sqrt(h.coerceIn(0.0, 1.0)))).toInt()
    }

    companion object {
        fun valid(lat: Double?, lng: Double?): MarketPoint? =
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) MarketPoint(lat, lng) else null

        fun optional(lat: Double?, lng: Double?): MarketPoint? {
            if (lat == null && lng == null) return null
            return valid(lat, lng) ?: throw BadRequestException("Invalid coordinates", "MARKET_POINT_INVALID")
        }
    }
}
