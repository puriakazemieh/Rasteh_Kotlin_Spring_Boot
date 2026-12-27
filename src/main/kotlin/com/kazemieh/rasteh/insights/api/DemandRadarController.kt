package com.kazemieh.rasteh.insights.api

import com.kazemieh.rasteh.insights.application.DemandRadarItemDto
import com.kazemieh.rasteh.insights.application.DemandRadarService
import com.kazemieh.rasteh.insights.domain.PriceCompetitivenessReport
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

data class BenchmarkPriceRequest(val myPriceMinorUnits: Long, val localPricesMinorUnits: List<Long>)

@RestController
@RequestMapping("/api/v1/insights")
class DemandRadarController(private val service: DemandRadarService) {
    @GetMapping("/clusters/{clusterId}/demand-radar")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun getDemandRadar(@PathVariable clusterId: Long): List<DemandRadarItemDto> =
        service.getClusterDemandRadar(clusterId)

    @PostMapping("/price-benchmark")
    fun benchmarkPrice(@RequestBody req: BenchmarkPriceRequest): PriceCompetitivenessReport =
        service.benchmarkPrice(req.myPriceMinorUnits, req.localPricesMinorUnits)
}
