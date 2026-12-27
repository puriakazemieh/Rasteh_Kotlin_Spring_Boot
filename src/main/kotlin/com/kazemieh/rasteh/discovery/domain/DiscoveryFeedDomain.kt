package com.kazemieh.rasteh.discovery.domain

import com.kazemieh.rasteh.search.domain.PersianTextNormalizer
import java.time.LocalDate
import java.util.UUID

object SavedSearchPolicy {
    const val MAX_SAVED_SEARCHES_PER_USER = 20

    fun matchesOffer(
        savedQueryNormalized: String,
        savedMaxPriceMinorUnits: Long?,
        offerTitle: String,
        offerPriceMinorUnits: Long?,
        offerStale: Boolean,
    ): Boolean {
        if (offerStale) return false
        if (savedMaxPriceMinorUnits != null && (offerPriceMinorUnits == null || offerPriceMinorUnits > savedMaxPriceMinorUnits)) {
            return false
        }
        val tokens = PersianTextNormalizer.tokenize(savedQueryNormalized)
        if (tokens.isEmpty()) return true
        val normalizedTitle = PersianTextNormalizer.normalize(offerTitle)
        return tokens.all { normalizedTitle.contains(it) }
    }

    fun dailyDigestDedupeKey(userId: Long, savedSearchId: UUID, day: LocalDate): String =
        "saved-search-digest:$userId:$savedSearchId:$day"
}
