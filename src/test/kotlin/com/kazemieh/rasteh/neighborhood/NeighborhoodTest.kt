package com.kazemieh.rasteh.neighborhood

import com.kazemieh.rasteh.neighborhood.application.NeighborhoodService
import com.kazemieh.rasteh.neighborhood.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

class NeighborhoodTest {
    @Test
    fun `blocks self-vote, duplicate season vote, and hides expired bulletins`() {
        val now = Instant.parse("2026-06-01T10:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val voteRepo = mockk<NeighborhoodFaveVoteRepository>()
        val bulletinRepo = mockk<NeighborhoodBulletinRepository>()
        val service = NeighborhoodService(mockk(relaxed = true), voteRepo, bulletinRepo, clock)

        assertThrows(IllegalArgumentException::class.java) {
            service.castFaveVote(1L, "coffee", 5L, 99L, 99L, "2026-Q2")
        }
        every { voteRepo.existsByCircleIdAndCategorySlugAndVoterUserIdAndSeasonKey(1L, "coffee", 10L, "2026-Q2") } returns true
        assertThrows(IllegalArgumentException::class.java) {
            service.castFaveVote(1L, "coffee", 5L, 99L, 10L, "2026-Q2")
        }

        every { bulletinRepo.findAllByCircleIdOrderByPublishedAtDesc(1L) } returns listOf(
            NeighborhoodBulletinEntity(id = 1L, circleId = 1L, titleFa = "فعال", expiresAt = OffsetDateTime.ofInstant(now.plusSeconds(3600), ZoneOffset.UTC)),
            NeighborhoodBulletinEntity(id = 2L, circleId = 1L, titleFa = "منقضی", expiresAt = OffsetDateTime.ofInstant(now.minusSeconds(3600), ZoneOffset.UTC)),
        )
        val active = service.listActiveBulletins(1L)
        assertEquals(1, active.size)
        assertEquals("فعال", active.single().titleFa)
    }
}
