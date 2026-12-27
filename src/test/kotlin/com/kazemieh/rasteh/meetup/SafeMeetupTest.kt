package com.kazemieh.rasteh.meetup

import com.kazemieh.rasteh.meetup.application.SafeMeetupService
import com.kazemieh.rasteh.meetup.domain.HandoverStatus
import com.kazemieh.rasteh.meetup.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.util.Optional

class SafeMeetupTest {
    @Test
    fun `rejects unverified spots and restricts handover transitions to participants`() {
        val spotRepo = mockk<SafeMeetupSpotRepository>()
        val apptRepo = mockk<HandoverAppointmentRepository>()
        every { spotRepo.findById(1L) } returns Optional.of(SafeMeetupSpotEntity(id = 1L, verified = false, active = true))
        val service = SafeMeetupService(spotRepo, apptRepo)

        assertThrows(IllegalArgumentException::class.java) {
            service.proposeAppointment(10L, null, 1L, 2L, 3L, OffsetDateTime.now().plusHours(2))
        }

        val appt = HandoverAppointmentEntity(id = 7L, buyerUserId = 2L, sellerUserId = 3L, status = HandoverStatus.PROPOSED.name)
        every { apptRepo.findById(7L) } returns Optional.of(appt)
        every { apptRepo.save(any()) } answers { firstArg() }

        assertThrows(SecurityException::class.java) {
            service.transitionAppointment(7L, 999L, HandoverStatus.CONFIRMED)
        }
        val confirmed = service.transitionAppointment(7L, 3L, HandoverStatus.CONFIRMED)
        assertEquals(HandoverStatus.CONFIRMED.name, confirmed.status)
    }
}
