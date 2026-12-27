package com.kazemieh.rasteh.wholesale.domain

enum class ProformaStatus {
    ISSUED,
    ACCEPTED,
    EXPIRED,
    CANCELLED,
}

data class WholesaleTierPoint(
    val minQuantity: Int,
    val unitPriceMinorUnits: Long,
)

data class ProformaLineInput(
    val offerId: Long,
    val titleFa: String,
    val quantity: Int,
    val unitPriceMinorUnits: Long,
)

data class ProformaTotals(
    val subtotalMinorUnits: Long,
    val taxMinorUnits: Long,
    val totalMinorUnits: Long,
)

/**
 * Exact integer IRR wholesale pricing engine (zero Float/Double money math).
 */
object WholesalePricingEngine {
    fun validateTiers(tiers: List<WholesaleTierPoint>) {
        require(tiers.isNotEmpty()) { "At least one tier is required" }
        val sorted = tiers.sortedBy { it.minQuantity }
        sorted.forEach {
            require(it.minQuantity >= 2) { "Wholesale minQuantity must be >= 2" }
            require(it.unitPriceMinorUnits > 0L) { "Tier unitPriceMinorUnits must be positive IRR" }
        }
        for (i in 1 until sorted.size) {
            require(sorted[i].minQuantity > sorted[i - 1].minQuantity) { "Duplicate minQuantity in tiers" }
            require(sorted[i].unitPriceMinorUnits <= sorted[i - 1].unitPriceMinorUnits) {
                "Wholesale tiers must be non-increasing in unit price as quantity rises"
            }
        }
    }

    fun selectUnitPriceMinorUnits(
        baseUnitPriceMinorUnits: Long,
        tiers: List<WholesaleTierPoint>,
        requestedQuantity: Int,
    ): Long {
        require(requestedQuantity > 0) { "requestedQuantity must be positive" }
        require(baseUnitPriceMinorUnits > 0L) { "baseUnitPriceMinorUnits must be positive IRR" }
        return tiers
            .filter { it.minQuantity <= requestedQuantity }
            .maxByOrNull { it.minQuantity }
            ?.unitPriceMinorUnits
            ?: baseUnitPriceMinorUnits
    }

    fun calculateProformaTotals(lines: List<ProformaLineInput>, taxRatePercent: Int = 0): ProformaTotals {
        require(lines.isNotEmpty()) { "Proforma must contain at least one line" }
        require(taxRatePercent in 0..30) { "taxRatePercent must be 0..30" }
        var subtotal = 0L
        lines.forEach { line ->
            require(line.quantity > 0 && line.unitPriceMinorUnits > 0L) { "Invalid line item" }
            subtotal = Math.addExact(subtotal, Math.multiplyExact(line.unitPriceMinorUnits, line.quantity.toLong()))
        }
        val tax = Math.multiplyExact(subtotal, taxRatePercent.toLong()) / 100L
        val total = Math.addExact(subtotal, tax)
        return ProformaTotals(subtotal, tax, total)
    }
}
