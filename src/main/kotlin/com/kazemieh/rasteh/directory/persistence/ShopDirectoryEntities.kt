package com.kazemieh.rasteh.directory.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.UpdateTimestamp
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "shop_opening_hours")
class ShopOpeningHourEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: UUID = UUID.randomUUID(),
    @Column(name = "day_of_week", nullable = false) var dayOfWeek: Short = 0,
    @Column(name = "shift_index", nullable = false) var shiftIndex: Short = 0,
    @Column(name = "open_minute") var openMinute: Short? = null,
    @Column(name = "close_minute") var closeMinute: Short? = null,
    @Column(name = "is_closed", nullable = false) var isClosed: Boolean = false,
    @Column(name = "special_note", length = 160) var specialNote: String? = null,
)

@Entity
@Table(name = "shop_amenities")
class ShopAmenitiesEntity(
    @Id @Column(name = "shop_location_id") var shopLocationId: UUID = UUID.randomUUID(),
    @Column(name = "has_parking", nullable = false) var hasParking: Boolean = false,
    @Column(name = "near_metro", nullable = false) var nearMetro: Boolean = false,
    @Column(name = "accepts_card", nullable = false) var acceptsCard: Boolean = true,
    @Column(name = "wheelchair_accessible", nullable = false) var wheelchairAccessible: Boolean = false,
    @Column(name = "wholesale_available", nullable = false) var wholesaleAvailable: Boolean = false,
    @Column(name = "retail_available", nullable = false) var retailAvailable: Boolean = true,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

interface ShopOpeningHourRepository : JpaRepository<ShopOpeningHourEntity, UUID> {
    fun findAllByShopLocationIdOrderByDayOfWeekAscShiftIndexAsc(shopLocationId: UUID): List<ShopOpeningHourEntity>
}

interface ShopAmenitiesRepository : JpaRepository<ShopAmenitiesEntity, UUID>
