package com.kazemieh.rasteh.basket.domain

enum class SpecDataType {
    NUMBER,
    ENUM,
    BOOLEAN,
}

data class SpecFilterCriterion(
    val specKey: String,
    val dataType: SpecDataType,
    val minNumeric: Double? = null,
    val maxNumeric: Double? = null,
    val equalsText: String? = null,
)

data class OfferSpecValueData(
    val offerId: Long,
    val specKey: String,
    val numericValue: Double? = null,
    val textValue: String? = null,
)

object ParametricFilterMatcher {
    fun matchesAll(
        offerSpecs: List<OfferSpecValueData>,
        criteria: List<SpecFilterCriterion>,
    ): Boolean {
        if (criteria.isEmpty()) return true
        val byKey = offerSpecs.associateBy { it.specKey }
        return criteria.all { c ->
            val value = byKey[c.specKey] ?: return@all false
            when (c.dataType) {
                SpecDataType.NUMBER -> {
                    val num = value.numericValue ?: return@all false
                    val okMin = c.minNumeric == null || num >= c.minNumeric
                    val okMax = c.maxNumeric == null || num <= c.maxNumeric
                    okMin && okMax
                }
                SpecDataType.ENUM, SpecDataType.BOOLEAN -> {
                    val expected = c.equalsText?.trim() ?: return@all false
                    value.textValue?.trim()?.equals(expected, ignoreCase = true) == true
                }
            }
        }
    }
}

data class BasketDemandItem(
    val productKey: String,
    val quantity: Int,
)

data class CandidateShopOffer(
    val shopLocationId: Long,
    val clusterId: Long,
    val offerId: Long,
    val productKey: String,
    val unitPriceMinorUnits: Long,
    val stockCount: Int,
    val stale: Boolean,
    val active: Boolean,
)

data class BasketLineAllocation(
    val productKey: String,
    val quantity: Int,
    val shopLocationId: Long,
    val offerId: Long,
    val unitPriceMinorUnits: Long,
    val lineTotalMinorUnits: Long,
)

data class BasketPlanOption(
    val shopLocationIds: List<Long>,
    val totalMinorUnits: Long,
    val currency: String = "IRR",
    val coveredAllItems: Boolean,
    val missingProductKeys: List<String>,
    val allocations: List<BasketLineAllocation>,
)

data class BasketOptimizationResult(
    val bestSingleShop: BasketPlanOption?,
    val bestTwoShopInCluster: BasketPlanOption?,
    val warnings: List<String>,
)

/**
 * Pure exact-integer IRR optimizer (Geizhals.de Merklisten adaptation).
 * Never uses Float/Double for money. Excludes stale, inactive, or insufficient-stock offers.
 */
object LocalBasketOptimizer {
    fun evaluate(
        demand: List<BasketDemandItem>,
        candidates: List<CandidateShopOffer>,
        targetClusterId: Long? = null,
    ): BasketOptimizationResult {
        require(demand.isNotEmpty()) { "Basket demand items must not be empty" }
        demand.forEach { require(it.quantity > 0) { "Demand quantity for ${it.productKey} must be positive" } }

        val warnings = mutableListOf<String>()
        val staleSkipped = candidates.count { it.stale && it.active }
        if (staleSkipped > 0) {
            warnings += "STALE_OFFERS_EXCLUDED:$staleSkipped"
        }

        val validOffers = candidates.filter { offer ->
            offer.active &&
                !offer.stale &&
                offer.unitPriceMinorUnits > 0L &&
                (targetClusterId == null || offer.clusterId == targetClusterId)
        }

        val offersByShop = validOffers.groupBy { it.shopLocationId }
        val singleShopPlans = offersByShop.keys.map { shopId ->
            buildPlan(demand, listOf(shopId), validOffers)
        }
        val bestSingle = singleShopPlans
            .filter { it.allocations.isNotEmpty() }
            .sortedWith(
                compareByDescending<BasketPlanOption> { it.coveredAllItems }
                    .thenBy { it.missingProductKeys.size }
                    .thenBy { it.totalMinorUnits },
            )
            .firstOrNull()

        val clusterGroups = validOffers.groupBy { it.clusterId }
        val twoShopPlans = mutableListOf<BasketPlanOption>()
        clusterGroups.values.forEach { clusterOffers ->
            val shopIds = clusterOffers.map { it.shopLocationId }.distinct().sorted()
            for (i in shopIds.indices) {
                for (j in i + 1 until shopIds.size) {
                    twoShopPlans += buildPlan(demand, listOf(shopIds[i], shopIds[j]), clusterOffers)
                }
            }
        }
        val bestTwo = twoShopPlans
            .filter { it.allocations.isNotEmpty() }
            .sortedWith(
                compareByDescending<BasketPlanOption> { it.coveredAllItems }
                    .thenBy { it.missingProductKeys.size }
                    .thenBy { it.totalMinorUnits },
            )
            .firstOrNull()

        return BasketOptimizationResult(
            bestSingleShop = bestSingle,
            bestTwoShopInCluster = bestTwo,
            warnings = warnings,
        )
    }

    private fun buildPlan(
        demand: List<BasketDemandItem>,
        allowedShopIds: List<Long>,
        pool: List<CandidateShopOffer>,
    ): BasketPlanOption {
        val allowedSet = allowedShopIds.toSet()
        val allocations = mutableListOf<BasketLineAllocation>()
        val missing = mutableListOf<String>()
        var total = 0L

        for (item in demand) {
            val bestOffer = pool
                .filter {
                    it.shopLocationId in allowedSet &&
                        it.productKey == item.productKey &&
                        it.stockCount >= item.quantity
                }
                .minByOrNull { it.unitPriceMinorUnits }

            if (bestOffer == null) {
                missing += item.productKey
            } else {
                val lineTotal = Math.multiplyExact(bestOffer.unitPriceMinorUnits, item.quantity.toLong())
                total = Math.addExact(total, lineTotal)
                allocations += BasketLineAllocation(
                    productKey = item.productKey,
                    quantity = item.quantity,
                    shopLocationId = bestOffer.shopLocationId,
                    offerId = bestOffer.offerId,
                    unitPriceMinorUnits = bestOffer.unitPriceMinorUnits,
                    lineTotalMinorUnits = lineTotal,
                )
            }
        }

        return BasketPlanOption(
            shopLocationIds = allowedShopIds,
            totalMinorUnits = total,
            currency = "IRR",
            coveredAllItems = missing.isEmpty(),
            missingProductKeys = missing,
            allocations = allocations,
        )
    }
}
