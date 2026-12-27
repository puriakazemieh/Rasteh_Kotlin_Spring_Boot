package com.kazemieh.rasteh.localservice.application

import com.kazemieh.rasteh.localservice.domain.ServiceBookingStateMachine
import com.kazemieh.rasteh.localservice.domain.ServiceBookingStatus
import com.kazemieh.rasteh.localservice.domain.TimeSlotOverlapChecker
import com.kazemieh.rasteh.localservice.persistence.ServiceBookingEntity
import com.kazemieh.rasteh.localservice.persistence.ServiceBookingRepository
import com.kazemieh.rasteh.localservice.persistence.ServiceCatalogItemEntity
import com.kazemieh.rasteh.localservice.persistence.ServiceCatalogItemRepository
import com.kazemieh.rasteh.localservice.persistence.SpecialistProfileEntity
import com.kazemieh.rasteh.localservice.persistence.SpecialistProfileRepository
import com.kazemieh.rasteh.trust.domain.VisitCodeCrypto
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime
import java.util.UUID

data class ServiceBookingCreatedResult(
    val booking: ServiceBookingEntity,
    val completionCode: String?,
)

@Service
class LocalServicesService(
    private val catalogRepository: ServiceCatalogItemRepository,
    private val specialistRepository: SpecialistProfileRepository,
    private val bookingRepository: ServiceBookingRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun listActiveCatalog(): List<ServiceCatalogItemEntity> =
        catalogRepository.findAllByActiveTrueOrderByTitleAsc()

    fun listVerifiedSpecialists(): List<SpecialistProfileEntity> =
        specialistRepository.findAllByVerifiedTrueOrderByDisplayNameAsc()

    @Transactional
    fun createBooking(
        userId: Long,
        serviceItemId: UUID,
        specialistId: UUID,
        slotStart: OffsetDateTime,
        slotEnd: OffsetDateTime,
        idempotencyKey: String,
    ): ServiceBookingCreatedResult {
        val cleanKey = idempotencyKey.trim()
        require(cleanKey.isNotEmpty()) { "idempotencyKey must not be blank" }
        require(slotEnd.isAfter(slotStart)) { "slotEnd must be after slotStart" }

        bookingRepository.findByIdempotencyKey(cleanKey)?.let { existing ->
            return ServiceBookingCreatedResult(booking = existing, completionCode = null)
        }

        val serviceItem = catalogRepository.findById(serviceItemId)
            .filter { it.active }
            .orElseThrow { NoSuchElementException("Active service item not found") }
        val specialist = specialistRepository.findById(specialistId)
            .orElseThrow { NoSuchElementException("Specialist not found") }
        require(specialist.verified) { "Cannot book an unverified specialist" }
        require(specialist.userId != userId) { "Specialists cannot book themselves" }

        val activeBookings = bookingRepository.findAllBySpecialistIdAndStatusIn(
            specialistId,
            listOf(ServiceBookingStatus.REQUESTED, ServiceBookingStatus.ASSIGNED, ServiceBookingStatus.IN_PROGRESS),
        )
        val hasConflict = activeBookings.any { TimeSlotOverlapChecker.overlaps(slotStart, slotEnd, it.slotStart, it.slotEnd) }
        require(!hasConflict) { "Specialist already has a booking overlapping this time slot" }

        val code = VisitCodeCrypto.generateCode()
        val saved = bookingRepository.save(
            ServiceBookingEntity(
                userId = userId,
                serviceItemId = serviceItem.id,
                specialistId = specialist.id,
                slotStart = slotStart,
                slotEnd = slotEnd,
                status = ServiceBookingStatus.REQUESTED,
                estimatedMinorUnits = serviceItem.baseTariffMinorUnits,
                completionCodeHash = VisitCodeCrypto.hash(code),
                idempotencyKey = cleanKey.take(120),
            ),
        )
        return ServiceBookingCreatedResult(booking = saved, completionCode = code)
    }

    @Transactional
    fun completeBooking(
        specialistUserId: Long,
        bookingId: UUID,
        candidateCode: String,
    ): ServiceBookingEntity {
        val booking = bookingRepository.findById(bookingId)
            .orElseThrow { NoSuchElementException("Booking not found") }
        val specialist = specialistRepository.findById(booking.specialistId)
            .orElseThrow { NoSuchElementException("Specialist not found") }
        if (specialist.userId != specialistUserId) {
            throw SecurityException("Only the assigned specialist may complete this booking")
        }
        require(booking.completionCodeUsedAt == null) { "Completion code has already been used" }
        val expectedHash = booking.completionCodeHash ?: throw IllegalStateException("Missing completion code")
        require(VisitCodeCrypto.matches(candidateCode, expectedHash)) { "Invalid completion code" }
        ServiceBookingStateMachine.requireTransition(booking.status, ServiceBookingStatus.COMPLETED)

        val item = catalogRepository.findById(booking.serviceItemId).orElse(null)
        val warrantyDays = (item?.warrantyDays ?: 7).toLong()
        val now = OffsetDateTime.now(clock)

        booking.status = ServiceBookingStatus.COMPLETED
        booking.completionCodeUsedAt = now
        booking.warrantyUntil = now.plusDays(warrantyDays)
        return bookingRepository.save(booking)
    }

    fun listMyBookings(userId: Long): List<ServiceBookingEntity> =
        bookingRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
}
