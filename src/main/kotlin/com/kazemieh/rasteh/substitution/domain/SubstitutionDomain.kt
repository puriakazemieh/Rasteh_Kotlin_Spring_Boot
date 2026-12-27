package com.kazemieh.rasteh.substitution.domain

enum class SubstitutionPolicy {
    ASK_BUYER,
    CLOSEST_SPEC_SAME_OR_LOWER_PRICE,
    CANCEL_ITEM,
}

enum class SubstitutionStatus {
    PENDING,
    APPROVED,
    REJECTED,
    EXPIRED,
}

object SubstitutionPolicyGuard {
    fun computeDeltaMinorUnits(originalPriceMinorUnits: Long, proposedPriceMinorUnits: Long): Long {
        require(originalPriceMinorUnits > 0L) { "originalPriceMinorUnits must be positive IRR" }
        require(proposedPriceMinorUnits > 0L) { "proposedPriceMinorUnits must be positive IRR" }
        return Math.subtractExact(proposedPriceMinorUnits, originalPriceMinorUnits)
    }

    fun canAutoApprove(policy: SubstitutionPolicy, priceDeltaMinorUnits: Long): Boolean {
        if (priceDeltaMinorUnits > 0L) return false // NEVER auto-approve a price increase!
        return policy == SubstitutionPolicy.CLOSEST_SPEC_SAME_OR_LOWER_PRICE
    }
}
