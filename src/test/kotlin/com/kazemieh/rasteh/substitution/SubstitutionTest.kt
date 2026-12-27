package com.kazemieh.rasteh.substitution

import com.kazemieh.rasteh.substitution.application.SubstitutionService
import com.kazemieh.rasteh.substitution.domain.*
import com.kazemieh.rasteh.substitution.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional

class SubstitutionTest {
    @Test
    fun `never auto-approves price increase and expires stale proposal`() {
        val now = Instant.parse("2026-06-01T12:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val prefRepo = mockk<OrderSubstitutionPreferenceRepository>()
        val propRepo = mockk<SubstitutionProposalRepository>()
        every { prefRepo.findById(10L) } returns Optional.of(
            OrderSubstitutionPreferenceEntity(10L, 1L, SubstitutionPolicy.CLOSEST_SPEC_SAME_OR_LOWER_PRICE.name),
        )
        every { propRepo.save(any()) } answers { firstArg() }

        val service = SubstitutionService(prefRepo, propRepo, clock)
        val higher = service.proposeSubstitution(10L, 2L, 100L, 101L, "مدل بالاتر", 1_000_000L, 1_200_000L, OffsetDateTime.ofInstant(now.plusSeconds(600), ZoneOffset.UTC))
        assertEquals(200_000L, higher.priceDeltaMinorUnits)
        assertEquals(SubstitutionStatus.PENDING.name, higher.status)

        val lower = service.proposeSubstitution(10L, 2L, 100L, 102L, "مدل مشابه", 1_000_000L, 950_000L, OffsetDateTime.ofInstant(now.plusSeconds(600), ZoneOffset.UTC))
        assertEquals(-50_000L, lower.priceDeltaMinorUnits)
        assertEquals(SubstitutionStatus.APPROVED.name, lower.status)

        val expired = SubstitutionProposalEntity(
            id = 9L, status = SubstitutionStatus.PENDING.name,
            expiresAt = OffsetDateTime.ofInstant(now.minusSeconds(60), ZoneOffset.UTC),
        )
        every { propRepo.findById(9L) } returns Optional.of(expired)
        assertThrows(IllegalStateException::class.java) {
            service.decideProposal(9L, approve = true)
        }
        assertEquals(SubstitutionStatus.EXPIRED.name, expired.status)
    }
}
