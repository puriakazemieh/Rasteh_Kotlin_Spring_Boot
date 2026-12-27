package com.kazemieh.rasteh.insights

import com.kazemieh.rasteh.insights.application.DemandRadarService
import com.kazemieh.rasteh.insights.domain.*
import com.kazemieh.rasteh.insights.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class DemandRadarTest {
    @Test
    fun `enforces k-anonymity of 5 and computes exact Long IRR price competitiveness`() {
        val repo = mockk<LocalDemandSignalRepository>()
        every {
            repo.findAllByClusterIdAndSearchCountGreaterThanEqualOrderByZeroResultCountDesc(1L, 5)
        } returns listOf(
            LocalDemandSignalEntity(1L, 1L, 1L, "کابل فیبر نوری", 12, 7, "2026-06-01"),
            LocalDemandSignalEntity(2L, 1L, 1L, "کوئری کمیاب", 2, 2, "2026-06-01"), // defensive filter test
        )
        val service = DemandRadarService(repo)
        val items = service.getClusterDemandRadar(1L)
        assertEquals(1, items.size)
        assertEquals("کابل فیبر نوری", items.single().normalizedQuery)

        val report = service.benchmarkPrice(900_000L, listOf(1_000_000L, 1_000_000L, 1_200_000L))
        assertEquals(PricePosition.BELOW_MEDIAN, report.position)
        assertEquals(-100_000L, report.diffFromMedianMinorUnits)
        assertEquals(-10, report.diffPercent)
    }
}
