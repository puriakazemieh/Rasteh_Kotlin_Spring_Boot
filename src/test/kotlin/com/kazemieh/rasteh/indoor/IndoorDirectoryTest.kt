package com.kazemieh.rasteh.indoor

import com.kazemieh.rasteh.indoor.application.IndoorDirectoryService
import com.kazemieh.rasteh.indoor.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Optional

class IndoorDirectoryTest {
    @Test
    fun `builds versioned offline pack with deterministic sha256 checksum and bumps version on unit update`() {
        val buildingRepo = mockk<IndoorBuildingRepository>()
        val unitRepo = mockk<IndoorUnitLocationRepository>()
        val building = IndoorBuildingEntity(id = 3L, clusterId = 1L, nameFa = "پاساژ علاءالدین", floorsCount = 6, packVersion = 1)
        val unit = IndoorUnitLocationEntity(id = 1L, buildingId = 3L, shopLocationId = 50L, floorNumber = 2, corridorNameFa = "شرقی", unitNumber = "214")
        every { buildingRepo.findById(3L) } returns Optional.of(building)
        every { buildingRepo.save(any()) } answers { firstArg() }
        every { unitRepo.save(any()) } answers { firstArg() }
        every { unitRepo.findAllByBuildingIdOrderByFloorNumberAscUnitNumberAsc(3L) } returns listOf(unit)

        val service = IndoorDirectoryService(buildingRepo, unitRepo)
        val pack1 = service.buildOfflinePack(3L)
        assertEquals(64, pack1.sha256Checksum.length)
        assertEquals(1, pack1.packVersion)

        service.upsertUnit(3L, 51L, 3, "غربی", "305", "ورودی اصلی", true, "")
        assertEquals(2, building.packVersion)
        val pack2 = service.buildOfflinePack(3L)
        assertNotEquals(pack1.sha256Checksum, pack2.sha256Checksum)
    }
}
