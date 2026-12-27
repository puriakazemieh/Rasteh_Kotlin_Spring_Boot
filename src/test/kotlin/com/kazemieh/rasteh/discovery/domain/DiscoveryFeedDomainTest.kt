package com.kazemieh.rasteh.discovery.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class DiscoveryFeedDomainTest {
    @Test
    fun `matches fresh offers respecting Persian normalization and price ceiling`() {
        assertThat(
            SavedSearchPolicy.matchesOffer(
                savedQueryNormalized = "کابل افشان",
                savedMaxPriceMinorUnits = 300_000L,
                offerTitle = "كابلِ افشان ۲.۵ مسی",
                offerPriceMinorUnits = 250_000L,
                offerStale = false,
            ),
        ).isTrue()

        // Over max price
        assertThat(
            SavedSearchPolicy.matchesOffer("کابل افشان", 300_000L, "کابل افشان", 350_000L, false),
        ).isFalse()

        // Stale offer must never trigger alerts
        assertThat(
            SavedSearchPolicy.matchesOffer("کابل افشان", 300_000L, "کابل افشان", 200_000L, true),
        ).isFalse()
    }
}
