package com.kazemieh.rasteh.reviews

import com.kazemieh.rasteh.reviews.application.VerifiedReviewService
import com.kazemieh.rasteh.reviews.domain.*
import com.kazemieh.rasteh.reviews.persistence.VerifiedReviewRepository
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class VerifiedReviewTest {

    @Test
    fun `calculator weights verified purchase higher and reports verified share accurately`() {
        val summary = VerifiedReviewCalculator.summarize(
            listOf(
                ReviewScoreInput(ReviewVerificationType.VERIFIED_PURCHASE, 5, 5, 5), // weight 3, avg 5
                ReviewScoreInput(ReviewVerificationType.UNVERIFIED, 1, 1, 1),        // weight 1, avg 1
            ),
        )
        assertEquals(2, summary.totalCount)
        assertEquals(1, summary.verifiedCount)
        assertEquals(50, summary.verifiedSharePercent)
        // (5*3 + 1*1) / 4 = 4.0
        assertEquals(4.0, summary.weightedAverageScore, 0.001)
    }

    @Test
    fun `blocks self-review and duplicate review on the same reference`() {
        val repo = mockk<VerifiedReviewRepository>()
        every { repo.existsByUserIdAndReferenceTypeAndReferenceId(10L, "ORDER", 55L) } returns true

        val service = VerifiedReviewService(repo, mockk(relaxed = true), mockk(relaxed = true))

        assertThrows(IllegalArgumentException::class.java) {
            service.submitReview(99L, 1L, 99L, null, ReviewVerificationType.UNVERIFIED, "NONE", null, 5, 5, 5, "عالی")
        }
        assertThrows(IllegalArgumentException::class.java) {
            service.submitReview(10L, 1L, 99L, null, ReviewVerificationType.VERIFIED_PURCHASE, "ORDER", 55L, 5, 5, 5, "تکراری")
        }
    }
}
