package com.kazemieh.rasteh.surplus.domain

enum class SurplusConditionType {
    FRESH_SURPLUS,
    SEASONAL_CLEARANCE,
    OPEN_BOX,
}

object SurplusBagValidator {
    const val MIN_DISCOUNT_PERCENT = 30

    fun validate(
        conditionType: SurplusConditionType,
        conditionDisclosureFa: String,
        originalValueMinorUnits: Long,
        bagPriceMinorUnits: Long,
        quantityTotal: Int,
    ) {
        require(originalValueMinorUnits > 0L && bagPriceMinorUnits > 0L) { "Prices must be positive IRR" }
        require(bagPriceMinorUnits < originalValueMinorUnits) { "Bag price must be lower than original value" }
        require(quantityTotal > 0) { "quantityTotal must be positive" }
        if (conditionType == SurplusConditionType.OPEN_BOX) {
            require(conditionDisclosureFa.isNotBlank()) { "OPEN_BOX items require mandatory condition disclosure" }
        }
        val discountPct = ((originalValueMinorUnits - bagPriceMinorUnits) * 100L) / originalValueMinorUnits
        require(discountPct >= MIN_DISCOUNT_PERCENT) {
            "Surplus bag discount ($discountPct%) must be at least $MIN_DISCOUNT_PERCENT%"
        }
    }
}
