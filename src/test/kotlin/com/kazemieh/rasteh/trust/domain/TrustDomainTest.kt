package com.kazemieh.rasteh.trust.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class TrustDomainTest {
    @Test
    fun `enforces reservation state machine transitions`() {
        assertThat(QuoteReservationStateMachine.canTransition(ReservationStatus.REQUESTED, ReservationStatus.CONFIRMED)).isTrue()
        assertThat(QuoteReservationStateMachine.canTransition(ReservationStatus.CONFIRMED, ReservationStatus.VISITED)).isTrue()
        assertThat(QuoteReservationStateMachine.canTransition(ReservationStatus.VISITED, ReservationStatus.CANCELLED)).isFalse()
        assertThatThrownBy {
            QuoteReservationStateMachine.requireTransition(ReservationStatus.EXPIRED, ReservationStatus.VISITED)
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `hashes and verifies one-time visit code in constant time`() {
        val code = VisitCodeCrypto.generateCode()
        val hash = VisitCodeCrypto.hash(code)
        assertThat(code).hasSize(6)
        assertThat(VisitCodeCrypto.matches(code, hash)).isTrue()
        assertThat(VisitCodeCrypto.matches("000000", hash)).isFalse()
    }

    @Test
    fun `blocks self review and classifies eligibility cleanly`() {
        assertThatThrownBy {
            ReviewEligibilityResolver.resolve(10L, 10L, hasVerifiedPurchase = true, hasVerifiedVisit = true)
        }.isInstanceOf(IllegalArgumentException::class.java)

        assertThat(ReviewEligibilityResolver.resolve(10L, 20L, hasVerifiedPurchase = true, hasVerifiedVisit = false))
            .isEqualTo(TrustReviewType.VERIFIED_PURCHASE)
        assertThat(ReviewEligibilityResolver.resolve(10L, 20L, hasVerifiedPurchase = false, hasVerifiedVisit = true))
            .isEqualTo(TrustReviewType.VERIFIED_RESERVATION_OR_VISIT)
        assertThat(ReviewEligibilityResolver.resolve(10L, 20L, hasVerifiedPurchase = false, hasVerifiedVisit = false))
            .isEqualTo(TrustReviewType.GENERAL)
    }

    @Test
    fun `only verified visit events qualify as WVLO`() {
        assertThat(WvloPolicy.isWvloEvent("VISIT_VERIFIED")).isTrue()
        assertThat(WvloPolicy.isWvloEvent("CALL_TAPPED")).isFalse()
        assertThat(WvloPolicy.isWvloEvent("DIRECTION_TAPPED")).isFalse()
    }
}
