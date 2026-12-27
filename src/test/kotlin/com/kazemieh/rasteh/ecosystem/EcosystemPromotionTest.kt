package com.kazemieh.rasteh.ecosystem

import com.kazemieh.rasteh.ecosystem.application.EcosystemPromotionService
import com.kazemieh.rasteh.ecosystem.domain.*
import com.kazemieh.rasteh.ecosystem.persistence.*
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.util.Optional

class EcosystemPromotionTest {

    @Test
    fun `boost eligibility rejects unverified shop or stale offer and caps sponsored share at 20 percent`() {
        assertThrows(IllegalArgumentException::class.java) {
            PromotionEligibilityGuard.requireEligible(shopVerified = false, offerStale = false, offerActive = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PromotionEligibilityGuard.requireEligible(shopVerified = true, offerStale = true, offerActive = true)
        }

        val merged = PromotionEligibilityGuard.mergeWithSponsoredCap(
            organicOfferIds = (1L..20L).toList(),
            sponsoredOfferIds = listOf(101L, 102L, 103L, 104L, 105L),
            pageSize = 10,
        )
        val sponsoredCount = merged.count { it.label == PromotionEligibilityGuard.SPONSORED_LABEL }
        assertEquals(2, sponsoredCount) // 20% of 10 = 2 max
        assertTrue(merged.filter { it.offerId >= 100L }.all { it.label == "SPONSORED" })
    }

    @Test
    fun `anti-fake-discount blocks inflated base price and approves genuine historical discount`() {
        val history = listOf(10_000_000L, 10_000_000L, 10_200_000L)

        // Fake discount: inflating claimed base price to 15M to show fake discount
        assertThrows(IllegalArgumentException::class.java) {
            AntiFakeDiscountValidator.validateAndComputeDiscountPercent(
                claimedBasePriceMinorUnits = 15_000_000L,
                dealPriceMinorUnits = 9_900_000L,
                historicalPricesMinorUnits = history,
            )
        }

        // Genuine 15% discount below 10M median
        val pct = AntiFakeDiscountValidator.validateAndComputeDiscountPercent(
            claimedBasePriceMinorUnits = 10_000_000L,
            dealPriceMinorUnits = 8_500_000L,
            historicalPricesMinorUnits = history,
        )
        assertEquals(15, pct)
    }

    @Test
    fun `Kenar Rasteh partner blocks wildcard scopes, enforces immediate revocation, and records audit logs`() {
        assertThrows(IllegalArgumentException::class.java) {
            PartnerScopeGuard.validateScopes(listOf("*"))
        }

        val installRepo = mockk<PartnerInstallationRepository>()
        val auditRepo = mockk<PartnerAuditLogRepository>()
        every { auditRepo.save(any()) } answers { firstArg() }

        val activeInstall = PartnerInstallationEntity(
            id = 33L,
            partnerId = 9L,
            shopLocationId = 50L,
            grantedScopesJson = """["offers:read","inventory:sync"]""",
            consentedByUserId = 1L,
            revokedAt = null,
        )
        every { installRepo.findById(33L) } returns Optional.of(activeInstall)
        every { installRepo.save(any()) } answers { firstArg() }

        val service = EcosystemPromotionService(
            placementRepository = mockk(relaxed = true),
            flashDealRepository = mockk(relaxed = true),
            partnerRepository = mockk(relaxed = true),
            installationRepository = installRepo,
            auditLogRepository = auditRepo,
        )

        // Active with granted scope -> allowed
        every { installRepo.findFirstByPartnerIdAndShopLocationIdAndRevokedAtIsNull(9L, 50L) } returns activeInstall
        assertDoesNotThrow {
            service.authorizePartnerAction(9L, 50L, "inventory:sync", "PUSH_STOCK")
        }

        // Revoke immediately
        val revoked = service.revokeInstallation(33L)
        assertNotNull(revoked.revokedAt)

        // Post-revocation call must fail immediately and still log audit entry
        every { installRepo.findFirstByPartnerIdAndShopLocationIdAndRevokedAtIsNull(9L, 50L) } returns null
        assertThrows(SecurityException::class.java) {
            service.authorizePartnerAction(9L, 50L, "inventory:sync", "PUSH_STOCK")
        }
        verify(atLeast = 3) { auditRepo.save(any()) }
    }
}
