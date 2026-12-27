package com.kazemieh.rasteh.scorecard

import com.kazemieh.rasteh.scorecard.application.SellerScorecardService
import com.kazemieh.rasteh.scorecard.domain.*
import com.kazemieh.rasteh.scorecard.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional

class SellerScorecardTest {

    @Test
    fun `calculator handles zero denominators safely and penalizes OOS cancels and open complaints`() {
        val empty = SellerScorecardCalculator.compute(
            freshOffersCount = 0,
            totalOffersCount = 0,
            responseMedianMinutes = 0,
            oosCancelCount = 0,
            totalOrdersCount = 0,
            verifiedVisits30d = 0,
            openComplaintsCount = 0,
        )
        assertEquals(0.0, empty.freshnessSlaRate)
        assertEquals(0.0, empty.oosCancelRate)
        assertEquals(SellerTier.STANDARD, empty.tier)

        val topLocal = SellerScorecardCalculator.compute(
            freshOffersCount = 95,
            totalOffersCount = 100,
            responseMedianMinutes = 10,
            oosCancelCount = 1,
            totalOrdersCount = 100,
            verifiedVisits30d = 25,
            openComplaintsCount = 0,
        )
        assertEquals(SellerTier.TOP_LOCAL, topLocal.tier)
        assertTrue(topLocal.searchScoreDelta > 0.0)
        assertTrue("FRESHNESS_SLA_HIGH" in topLocal.rankingReasons)

        val degraded = SellerScorecardCalculator.compute(
            freshOffersCount = 95,
            totalOffersCount = 100,
            responseMedianMinutes = 10,
            oosCancelCount = 20,
            totalOrdersCount = 100,
            verifiedVisits30d = 25,
            openComplaintsCount = 2,
        )
        assertEquals(SellerTier.STANDARD, degraded.tier)
        assertTrue(degraded.searchScoreDelta < topLocal.searchScoreDelta)
        assertTrue("HIGH_OOS_CANCEL_PENALTY" in degraded.rankingReasons)
        assertTrue("OPEN_GUARANTEE_COMPLAINTS_PENALTY" in degraded.rankingReasons)
    }

    @Test
    fun `public trust card filters expired badges and exposes no raw documents or reviewer IDs`() {
        val now = Instant.parse("2026-06-01T10:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val snapshotRepo = mockk<SellerHealthSnapshotRepository>()
        val badgeRepo = mockk<ShopTrustBadgeRepository>()

        every { snapshotRepo.findById(7L) } returns Optional.of(
            SellerHealthSnapshotEntity(
                shopLocationId = 7L,
                freshnessSlaRate = 0.92,
                responseMedianMinutes = 12,
                oosCancelRate = 0.01,
                verifiedVisits30d = 15,
                openComplaintsCount = 0,
                tier = SellerTier.TOP_LOCAL.name,
                computedAt = OffsetDateTime.ofInstant(now, ZoneOffset.UTC),
            ),
        )
        every { badgeRepo.findAllByShopLocationId(7L) } returns listOf(
            ShopTrustBadgeEntity(
                id = 1L,
                shopLocationId = 7L,
                badgeType = TrustBadgeType.PHYSICAL_VERIFIED.name,
                verifiedAt = OffsetDateTime.ofInstant(now.minusSeconds(86400), ZoneOffset.UTC),
                expiresAt = OffsetDateTime.ofInstant(now.plusSeconds(86400), ZoneOffset.UTC),
                reviewerUserId = 999L,
            ),
            ShopTrustBadgeEntity(
                id = 2L,
                shopLocationId = 7L,
                badgeType = TrustBadgeType.LICENSE_VERIFIED.name,
                verifiedAt = OffsetDateTime.ofInstant(now.minusSeconds(172800), ZoneOffset.UTC),
                expiresAt = OffsetDateTime.ofInstant(now.minusSeconds(3600), ZoneOffset.UTC),
                reviewerUserId = 999L,
            ),
        )

        val service = SellerScorecardService(snapshotRepo, badgeRepo, mockk(relaxed = true), clock)
        val card = service.getPublicTrustCard(7L)
        assertEquals(SellerTier.TOP_LOCAL, card.tier)
        assertEquals(1, card.activeBadges.size)
        assertEquals(TrustBadgeType.PHYSICAL_VERIFIED.name, card.activeBadges.single().badgeType)
    }
}
