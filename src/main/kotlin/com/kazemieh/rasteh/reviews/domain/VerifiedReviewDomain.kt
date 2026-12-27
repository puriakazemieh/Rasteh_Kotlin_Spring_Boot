package com.kazemieh.rasteh.reviews.domain

enum class ReviewVerificationType {
    VERIFIED_PURCHASE,
    VERIFIED_VISIT,
    UNVERIFIED,
}

data class ReviewScoreInput(
    val verificationType: ReviewVerificationType,
    val priceHonestyScore: Int,
    val stockAccuracyScore: Int,
    val serviceScore: Int,
)

data class ReviewSummaryMetrics(
    val totalCount: Int,
    val verifiedCount: Int,
    val unverifiedCount: Int,
    val verifiedSharePercent: Int,
    val weightedAverageScore: Double,
    val averagePriceHonesty: Double,
    val averageStockAccuracy: Double,
    val averageService: Double,
)

object VerifiedReviewCalculator {
    fun validateScores(priceHonesty: Int, stockAccuracy: Int, service: Int) {
        require(priceHonesty in 1..5) { "priceHonestyScore must be 1..5" }
        require(stockAccuracy in 1..5) { "stockAccuracyScore must be 1..5" }
        require(service in 1..5) { "serviceScore must be 1..5" }
    }

    fun summarize(reviews: List<ReviewScoreInput>): ReviewSummaryMetrics {
        if (reviews.isEmpty()) {
            return ReviewSummaryMetrics(0, 0, 0, 0, 0.0, 0.0, 0.0, 0.0)
        }
        val verified = reviews.count { it.verificationType != ReviewVerificationType.UNVERIFIED }
        val unverified = reviews.size - verified
        val verifiedSharePct = (verified * 100) / reviews.size

        var weightedSum = 0.0
        var totalWeight = 0.0
        var priceSum = 0.0
        var stockSum = 0.0
        var serviceSum = 0.0

        reviews.forEach { r ->
            val avg = (r.priceHonestyScore + r.stockAccuracyScore + r.serviceScore) / 3.0
            val weight = when (r.verificationType) {
                ReviewVerificationType.VERIFIED_PURCHASE -> 3.0
                ReviewVerificationType.VERIFIED_VISIT -> 2.0
                ReviewVerificationType.UNVERIFIED -> 1.0
            }
            weightedSum += avg * weight
            totalWeight += weight
            priceSum += r.priceHonestyScore
            stockSum += r.stockAccuracyScore
            serviceSum += r.serviceScore
        }

        return ReviewSummaryMetrics(
            totalCount = reviews.size,
            verifiedCount = verified,
            unverifiedCount = unverified,
            verifiedSharePercent = verifiedSharePct,
            weightedAverageScore = if (totalWeight == 0.0) 0.0 else weightedSum / totalWeight,
            averagePriceHonesty = priceSum / reviews.size,
            averageStockAccuracy = stockSum / reviews.size,
            averageService = serviceSum / reviews.size,
        )
    }
}
