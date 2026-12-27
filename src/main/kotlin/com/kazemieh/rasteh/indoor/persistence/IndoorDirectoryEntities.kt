package com.kazemieh.rasteh.indoor.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "indoor_buildings")
class IndoorBuildingEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "cluster_id", nullable = false) var clusterId: Long = 0,
    @Column(name = "name_fa", nullable = false, length = 200) var nameFa: String = "",
    @Column(name = "floors_count", nullable = false) var floorsCount: Int = 1,
    @Column(name = "entrances_json", nullable = false, columnDefinition = "TEXT") var entrancesJson: String = "[]",
    @Column(name = "pack_version", nullable = false) var packVersion: Int = 1,
    @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "indoor_unit_locations")
class IndoorUnitLocationEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "building_id", nullable = false) var buildingId: Long = 0,
    @Column(name = "shop_location_id", nullable = false, unique = true) var shopLocationId: Long = 0,
    @Column(name = "floor_number", nullable = false) var floorNumber: Int = 0,
    @Column(name = "corridor_name_fa", nullable = false, length = 120) var corridorNameFa: String = "",
    @Column(name = "unit_number", nullable = false, length = 48) var unitNumber: String = "",
    @Column(name = "nearest_entrance_fa", nullable = false, length = 160) var nearestEntranceFa: String = "",
    @Column(name = "has_elevator_access", nullable = false) var hasElevatorAccess: Boolean = false,
    @Column(name = "notes_fa", nullable = false, length = 255) var notesFa: String = "",
)

interface IndoorBuildingRepository : JpaRepository<IndoorBuildingEntity, Long> {
    fun findAllByClusterIdOrderByIdAsc(clusterId: Long): List<IndoorBuildingEntity>
}

interface IndoorUnitLocationRepository : JpaRepository<IndoorUnitLocationEntity, Long> {
    fun findAllByBuildingIdOrderByFloorNumberAscUnitNumberAsc(buildingId: Long): List<IndoorUnitLocationEntity>
    fun findAllByBuildingIdAndFloorNumberOrderByUnitNumberAsc(buildingId: Long, floorNumber: Int): List<IndoorUnitLocationEntity>
}
