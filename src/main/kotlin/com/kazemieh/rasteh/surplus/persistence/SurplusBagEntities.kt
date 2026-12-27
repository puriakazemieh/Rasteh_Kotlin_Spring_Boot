package com.kazemieh.rasteh.surplus.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "surplus_local_bags")
class SurplusLocalBagEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "title_fa", nullable = false, length = 180) var titleFa: String = "",
    @Column(name = "condition_type", nullable = false, length = 32) var conditionType: String = "FRESH_SURPLUS",
    @Column(name = "condition_disclosure_fa", nullable = false, length = 512) var conditionDisclosureFa: String = "",
    @Column(name = "original_value_minor_units", nullable = false) var originalValueMinorUnits: Long = 0,
    @Column(name = "bag_price_minor_units", nullable = false) var bagPriceMinorUnits: Long = 0,
    @Column(name = "quantity_total", nullable = false) var quantityTotal: Int = 1,
    @Column(name = "quantity_remaining", nullable = false) var quantityRemaining: Int = 1,
    @Column(name = "pickup_window_start", nullable = false) var pickupWindowStart: OffsetDateTime = OffsetDateTime.now(),
    @Column(name = "pickup_window_end", nullable = false) var pickupWindowEnd: OffsetDateTime = OffsetDateTime.now(),
    @Column(name = "active", nullable = false) var active: Boolean = true,
    @Column(name = "created_at", nullable = false) var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "surplus_bag_reservations")
class SurplusBagReservationEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "bag_id", nullable = false) var bagId: Long = 0,
    @Column(name = "user_id", nullable = false) var userId: Long = 0,
    @Column(name = "quantity", nullable = false) var quantity: Int = 1,
    @Column(name = "total_minor_units", nullable = false) var totalMinorUnits: Long = 0,
    @Column(name = "status", nullable = false, length = 24) var status: String = "RESERVED",
    @Column(name = "created_at", nullable = false) var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

interface SurplusLocalBagRepository : JpaRepository<SurplusLocalBagEntity, Long> {
    fun findAllByActiveTrueAndPickupWindowEndAfterAndQuantityRemainingGreaterThanOrderByPickupWindowEndAsc(
        now: OffsetDateTime,
        minRemaining: Int = 0,
    ): List<SurplusLocalBagEntity>
}

interface SurplusBagReservationRepository : JpaRepository<SurplusBagReservationEntity, Long>
