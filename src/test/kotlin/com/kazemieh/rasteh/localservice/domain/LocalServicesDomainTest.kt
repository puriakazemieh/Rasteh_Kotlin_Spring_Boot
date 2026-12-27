package com.kazemieh.rasteh.localservice.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime

class LocalServicesDomainTest {
    @Test
    fun `detects overlapping time slots accurately and allows back-to-back slots`() {
        val t10 = OffsetDateTime.parse("2026-12-28T10:00:00+03:30")
        val t12 = OffsetDateTime.parse("2026-12-28T12:00:00+03:30")
        val t11 = OffsetDateTime.parse("2026-12-28T11:00:00+03:30")
        val t14 = OffsetDateTime.parse("2026-12-28T14:00:00+03:30")

        assertThat(TimeSlotOverlapChecker.overlaps(t10, t12, t11, t14)).isTrue()
        assertThat(TimeSlotOverlapChecker.overlaps(t10, t12, t12, t14)).isFalse()
    }

    @Test
    fun `enforces service booking state transitions`() {
        assertThat(ServiceBookingStateMachine.canTransition(ServiceBookingStatus.REQUESTED, ServiceBookingStatus.ASSIGNED)).isTrue()
        assertThat(ServiceBookingStateMachine.canTransition(ServiceBookingStatus.IN_PROGRESS, ServiceBookingStatus.COMPLETED)).isTrue()
        assertThat(ServiceBookingStateMachine.canTransition(ServiceBookingStatus.CANCELLED, ServiceBookingStatus.COMPLETED)).isFalse()
    }
}
