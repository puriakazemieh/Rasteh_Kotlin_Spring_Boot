package com.kazemieh.rasteh.basket

import com.kazemieh.rasteh.basket.domain.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BasketOptimizerTest {

    @Test
    fun `parametric filter matches numeric ranges and discrete enum values accurately`() {
        val specs = listOf(
            OfferSpecValueData(1L, "power_watt", numericValue = 1200.0),
            OfferSpecValueData(1L, "voltage", textValue = "220V"),
        )
        assertTrue(
            ParametricFilterMatcher.matchesAll(
                specs,
                listOf(
                    SpecFilterCriterion("power_watt", SpecDataType.NUMBER, minNumeric = 1000.0, maxNumeric = 1500.0),
                    SpecFilterCriterion("voltage", SpecDataType.ENUM, equalsText = "220v"),
                ),
            ),
        )
        assertFalse(
            ParametricFilterMatcher.matchesAll(
                specs,
                listOf(SpecFilterCriterion("power_watt", SpecDataType.NUMBER, minNumeric = 1500.0)),
            ),
        )
        assertFalse(
            ParametricFilterMatcher.matchesAll(
                specs,
                listOf(SpecFilterCriterion("missing_key", SpecDataType.ENUM, equalsText = "X")),
            ),
        )
    }

    @Test
    fun `basket optimizer compares single shop vs two shops in exact Long IRR and excludes stale offers`() {
        val demand = listOf(
            BasketDemandItem("cable-hdmi", 2),
            BasketDemandItem("led-panel", 1),
        )
        val candidates = listOf(
            // Shop 1 has both items: 2*300k + 1*1M = 1,600,000 IRR
            CandidateShopOffer(1L, 10L, 101L, "cable-hdmi", 300_000L, 10, stale = false, active = true),
            CandidateShopOffer(1L, 10L, 102L, "led-panel", 1_000_000L, 5, stale = false, active = true),
            // Shop 2 has cheaper cable: 200k
            CandidateShopOffer(2L, 10L, 201L, "cable-hdmi", 200_000L, 10, stale = false, active = true),
            // Shop 3 has stale super-cheap panel (must be excluded!)
            CandidateShopOffer(3L, 10L, 301L, "led-panel", 100_000L, 5, stale = true, active = true),
        )

        val result = LocalBasketOptimizer.evaluate(demand, candidates, targetClusterId = 10L)
        assertNotNull(result.bestSingleShop)
        assertEquals(listOf(1L), result.bestSingleShop!!.shopLocationIds)
        assertEquals(1_600_000L, result.bestSingleShop!!.totalMinorUnits)
        assertTrue(result.bestSingleShop!!.coveredAllItems)

        assertNotNull(result.bestTwoShopInCluster)
        assertEquals(listOf(1L, 2L), result.bestTwoShopInCluster!!.shopLocationIds)
        // 2*200k (shop 2) + 1*1M (shop 1) = 1,400,000 IRR
        assertEquals(1_400_000L, result.bestTwoShopInCluster!!.totalMinorUnits)
        assertTrue(result.bestTwoShopInCluster!!.coveredAllItems)
        assertTrue(result.warnings.any { it.startsWith("STALE_OFFERS_EXCLUDED:1") })
    }
}
