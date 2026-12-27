package com.kazemieh.rasteh.insights.domain

enum class PricePosition {
    BELOW_MEDIAN,
    AT_MEDIAN,
    ABOVE_MEDIAN,
}

data class PriceCompetitivenessReport(
    val myPriceMinorUnits: Long,
    val localMedianMinorUnits: Long,
    val localMinMinorUnits: Long,
    val diffFromMedianMinorUnits: Long,
    val diffPercent: Int,
    val position: PricePosition,
)

object DemandRadarGuard {
    const val MIN_K_ANONYMITY = 5

    fun isPrivacySafe(searchCount: Int): Boolean = searchCount >= MIN_K_ANONYMITY
}

object PriceCompetitivenessAnalyzer {
    fun analyze(myPriceMinorUnits: Long, localPricesMinorUnits: List<Long>): PriceCompetitivenessReport {
        require(myPriceMinorUnits > 0L) { "myPriceMinorUnits must be positive IRR" }
        val sorted = localPricesMinorUnits.filter { it > 0L }.sorted()
        require(sorted.isNotEmpty()) { "At least one local price is required" }
        val median = sorted[sorted.size / 2]
        val min = sorted.first()
        val diff = Math.subtractExact(myPriceMinorUnits, median)
        val diffPct = ((diff * 100L) / median).toInt()
        val pos = when {
            diff < 0L -> PricePosition.BELOW_MEDIAN
            diff > 0L -> PricePosition.ABOVE_MEDIAN
            else -> PricePosition.AT_MEDIAN
        }
        return PriceCompetitivenessReport(myPriceMinorUnits, median, min, diff, diffPct, pos)
    }
}
