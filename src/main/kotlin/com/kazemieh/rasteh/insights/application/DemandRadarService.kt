package com.kazemieh.rasteh.insights.application

import com.kazemieh.rasteh.insights.domain.*
import com.kazemieh.rasteh.insights.persistence.LocalDemandSignalRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

data class DemandRadarItemDto(
    val normalizedQuery: String,
    val searchCount: Int,
    val zeroResultCount: Int,
    val windowDate: String,
)

@Service
class DemandRadarService(
    private val signalRepository: LocalDemandSignalRepository,
) {
    @Transactional(readOnly = true)
    fun getClusterDemandRadar(clusterId: Long): List<DemandRadarItemDto> =
        signalRepository
            .findAllByClusterIdAndSearchCountGreaterThanEqualOrderByZeroResultCountDesc(
                clusterId,
                DemandRadarGuard.MIN_K_ANONYMITY,
            )
            .filter { DemandRadarGuard.isPrivacySafe(it.searchCount) }
            .map { DemandRadarItemDto(it.normalizedQuery, it.searchCount, it.zeroResultCount, it.windowDate) }

    fun benchmarkPrice(myPriceMinorUnits: Long, localPricesMinorUnits: List<Long>): PriceCompetitivenessReport =
        PriceCompetitivenessAnalyzer.analyze(myPriceMinorUnits, localPricesMinorUnits)
}
