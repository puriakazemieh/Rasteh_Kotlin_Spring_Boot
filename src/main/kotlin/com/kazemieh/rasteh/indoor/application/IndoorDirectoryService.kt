package com.kazemieh.rasteh.indoor.application

import com.kazemieh.rasteh.indoor.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.time.Clock
import java.time.OffsetDateTime

data class PublicIndoorUnitDto(
    val shopLocationId: Long,
    val floorNumber: Int,
    val corridorNameFa: String,
    val unitNumber: String,
    val nearestEntranceFa: String,
    val hasElevatorAccess: Boolean,
    val notesFa: String,
)

data class OfflineBuildingPackDto(
    val buildingId: Long,
    val nameFa: String,
    val floorsCount: Int,
    val entrancesJson: String,
    val packVersion: Int,
    val sha256Checksum: String,
    val units: List<PublicIndoorUnitDto>,
)

@Service
class IndoorDirectoryService(
    private val buildingRepository: IndoorBuildingRepository,
    private val unitRepository: IndoorUnitLocationRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional(readOnly = true)
    fun listBuildings(clusterId: Long): List<IndoorBuildingEntity> =
        buildingRepository.findAllByClusterIdOrderByIdAsc(clusterId)

    @Transactional
    fun upsertUnit(
        buildingId: Long,
        shopLocationId: Long,
        floorNumber: Int,
        corridorNameFa: String,
        unitNumber: String,
        nearestEntranceFa: String,
        hasElevatorAccess: Boolean,
        notesFa: String,
    ): IndoorUnitLocationEntity {
        val building = buildingRepository.findById(buildingId)
            .orElseThrow { NoSuchElementException("Indoor building $buildingId not found") }
        require(unitNumber.isNotBlank()) { "unitNumber is required" }

        val saved = unitRepository.save(
            IndoorUnitLocationEntity(
                buildingId = buildingId,
                shopLocationId = shopLocationId,
                floorNumber = floorNumber,
                corridorNameFa = corridorNameFa.trim(),
                unitNumber = unitNumber.trim(),
                nearestEntranceFa = nearestEntranceFa.trim(),
                hasElevatorAccess = hasElevatorAccess,
                notesFa = notesFa.trim(),
            ),
        )
        building.packVersion += 1
        building.updatedAt = OffsetDateTime.now(clock)
        buildingRepository.save(building)
        return saved
    }

    @Transactional(readOnly = true)
    fun searchUnits(buildingId: Long, floorNumber: Int?, unitQuery: String?): List<PublicIndoorUnitDto> {
        val raw = if (floorNumber != null) {
            unitRepository.findAllByBuildingIdAndFloorNumberOrderByUnitNumberAsc(buildingId, floorNumber)
        } else {
            unitRepository.findAllByBuildingIdOrderByFloorNumberAscUnitNumberAsc(buildingId)
        }
        val cleanQuery = unitQuery?.trim()?.takeIf { it.isNotEmpty() }
        return raw
            .filter { cleanQuery == null || it.unitNumber.contains(cleanQuery, ignoreCase = true) || it.corridorNameFa.contains(cleanQuery, ignoreCase = true) }
            .map { it.toPublicDto() }
    }

    @Transactional(readOnly = true)
    fun buildOfflinePack(buildingId: Long): OfflineBuildingPackDto {
        val building = buildingRepository.findById(buildingId)
            .orElseThrow { NoSuchElementException("Indoor building $buildingId not found") }
        val units = unitRepository.findAllByBuildingIdOrderByFloorNumberAscUnitNumberAsc(buildingId)
            .map { it.toPublicDto() }

        val canonical = buildString {
            append(building.id).append('|').append(building.packVersion).append('|').append(building.nameFa)
            units.forEach { u ->
                append('|').append(u.shopLocationId).append(':').append(u.floorNumber).append(':').append(u.unitNumber)
            }
        }
        val checksum = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        return OfflineBuildingPackDto(
            buildingId = building.id ?: 0L,
            nameFa = building.nameFa,
            floorsCount = building.floorsCount,
            entrancesJson = building.entrancesJson,
            packVersion = building.packVersion,
            sha256Checksum = checksum,
            units = units,
        )
    }

    private fun IndoorUnitLocationEntity.toPublicDto() = PublicIndoorUnitDto(
        shopLocationId = shopLocationId,
        floorNumber = floorNumber,
        corridorNameFa = corridorNameFa,
        unitNumber = unitNumber,
        nearestEntranceFa = nearestEntranceFa,
        hasElevatorAccess = hasElevatorAccess,
        notesFa = notesFa,
    )
}
