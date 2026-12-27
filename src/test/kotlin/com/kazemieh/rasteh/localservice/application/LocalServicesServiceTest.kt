package com.kazemieh.rasteh.localservice.application

import com.kazemieh.rasteh.localservice.domain.ServiceBookingStatus
import com.kazemieh.rasteh.localservice.persistence.ServiceBookingEntity
import com.kazemieh.rasteh.localservice.persistence.ServiceBookingRepository
import com.kazemieh.rasteh.localservice.persistence.ServiceCatalogItemEntity
import com.kazemieh.rasteh.localservice.persistence.ServiceCatalogItemRepository
import com.kazemieh.rasteh.localservice.persistence.SpecialistProfileEntity
import com.kazemieh.rasteh.localservice.persistence.SpecialistProfileRepository
import com.kazemieh.rasteh.trust.domain.VisitCodeCrypto
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID

class LocalServicesServiceTest {
    private val catalogRepository = mockk<ServiceCatalogItemRepository>()
    private val specialistRepository = mockk<SpecialistProfileRepository>()
    private val bookingRepository = mockk<ServiceBookingRepository>()
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-27T12:00:00Z"), ZoneOffset.UTC)

    private val service = LocalServicesService(catalogRepository, specialistRepository, bookingRepository, fixedClock)

    @Test
    fun `rejects unverified specialist and overlapping double-booking`() {
        val itemId = UUID.randomUUID()
        val specId = UUID.randomUUID()
        val start = OffsetDateTime.parse("2026-12-28T10:00:00+03:30")
        val end = OffsetDateTime.parse("2026-12-28T12:00:00+03:30")

        every { bookingRepository.findByIdempotencyKey(any()) } returns null
        every { catalogRepository.findById(itemId) } returns Optional.of(
            ServiceCatalogItemEntity(id = itemId, title = "نصب لوستر", baseTariffMinorUnits = 800_000L, active = true),
        )
        every { specialistRepository.findById(specId) } returns Optional.of(
            SpecialistProfileEntity(id = specId, userId = 99L, verified = false),
        )

        assertThatThrownBy { service.createBooking(7L, itemId, specId, start, end, "b-1") }
            .hasMessageContaining("unverified")

        every { specialistRepository.findById(specId) } returns Optional.of(
            SpecialistProfileEntity(id = specId, userId = 99L, verified = true),
        )
        every { bookingRepository.findAllBySpecialistIdAndStatusIn(specId, any()) } returns listOf(
            ServiceBookingEntity(specialistId = specId, slotStart = start.plusMinutes(30), slotEnd = end.plusHours(1)),
        )

        assertThatThrownBy { service.createBooking(7L, itemId, specId, start, end, "b-2") }
            .hasMessageContaining("overlapping")
    }

    @Test
    fun `completes booking once with valid code activates warranty and blocks replay`() {
        val bookingId = UUID.randomUUID()
        val itemId = UUID.randomUUID()
        val specId = UUID.randomUUID()
        val code = "654321"
        val booking = ServiceBookingEntity(
            id = bookingId,
            serviceItemId = itemId,
            specialistId = specId,
            status = ServiceBookingStatus.IN_PROGRESS,
            completionCodeHash = VisitCodeCrypto.hash(code),
        )

        every { bookingRepository.findById(bookingId) } returns Optional.of(booking)
        every { specialistRepository.findById(specId) } returns Optional.of(SpecialistProfileEntity(id = specId, userId = 99L, verified = true))
        every { catalogRepository.findById(itemId) } returns Optional.of(ServiceCatalogItemEntity(id = itemId, warrantyDays = 14))
        every { bookingRepository.save(any()) } answers { firstArg() }

        val completed = service.completeBooking(99L, bookingId, code)
        assertThat(completed.status).isEqualTo(ServiceBookingStatus.COMPLETED)
        assertThat(completed.warrantyUntil).isEqualTo(OffsetDateTime.now(fixedClock).plusDays(14))

        assertThatThrownBy { service.completeBooking(99L, bookingId, code) }
            .hasMessageContaining("already been used")
    }
}
