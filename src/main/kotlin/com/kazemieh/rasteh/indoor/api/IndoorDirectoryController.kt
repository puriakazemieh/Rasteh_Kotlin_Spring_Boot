package com.kazemieh.rasteh.indoor.api

import com.kazemieh.rasteh.indoor.application.IndoorDirectoryService
import com.kazemieh.rasteh.indoor.application.OfflineBuildingPackDto
import com.kazemieh.rasteh.indoor.application.PublicIndoorUnitDto
import com.kazemieh.rasteh.indoor.persistence.IndoorBuildingEntity
import com.kazemieh.rasteh.indoor.persistence.IndoorUnitLocationEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

data class UpsertIndoorUnitRequest(
    val shopLocationId: Long,
    val floorNumber: Int,
    val corridorNameFa: String = "",
    val unitNumber: String,
    val nearestEntranceFa: String = "",
    val hasElevatorAccess: Boolean = false,
    val notesFa: String = "",
)

@RestController
@RequestMapping("/api/v1/indoor")
class IndoorDirectoryController(private val service: IndoorDirectoryService) {
    @GetMapping("/clusters/{clusterId}/buildings")
    fun listBuildings(@PathVariable clusterId: Long): List<IndoorBuildingEntity> =
        service.listBuildings(clusterId)

    @GetMapping("/buildings/{buildingId}/units")
    fun searchUnits(
        @PathVariable buildingId: Long,
        @RequestParam(required = false) floor: Int?,
        @RequestParam(required = false) q: String?,
    ): List<PublicIndoorUnitDto> =
        service.searchUnits(buildingId, floor, q)

    @PostMapping("/buildings/{buildingId}/units")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERADMIN')")
    fun upsertUnit(
        @PathVariable buildingId: Long,
        @RequestBody req: UpsertIndoorUnitRequest,
    ): IndoorUnitLocationEntity =
        service.upsertUnit(
            buildingId, req.shopLocationId, req.floorNumber, req.corridorNameFa,
            req.unitNumber, req.nearestEntranceFa, req.hasElevatorAccess, req.notesFa,
        )

    @GetMapping("/buildings/{buildingId}/offline-pack")
    fun getOfflinePack(@PathVariable buildingId: Long): OfflineBuildingPackDto =
        service.buildOfflinePack(buildingId)
}
