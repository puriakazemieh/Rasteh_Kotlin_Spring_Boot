package com.kazemieh.rasteh.localservice.api

import com.kazemieh.rasteh.localservice.application.LocalServicesService
import com.kazemieh.rasteh.localservice.application.ServiceBookingCreatedResult
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.OffsetDateTime
import java.util.UUID

data class CreateServiceBookingRequest(
    val serviceItemId: UUID,
    val specialistId: UUID,
    val slotStart: OffsetDateTime,
    val slotEnd: OffsetDateTime,
    val idempotencyKey: String,
)

data class CompleteServiceBookingRequest(val code: String)

@RestController
@RequestMapping("/api/v1/local-services")
class LocalServicesController(
    private val localServicesService: LocalServicesService,
) {
    @GetMapping("/catalog")
    fun catalog() = localServicesService.listActiveCatalog()

    @GetMapping("/specialists")
    fun specialists() = localServicesService.listVerifiedSpecialists()

    @GetMapping("/bookings/mine")
    fun myBookings(@AuthenticationPrincipal principal: UserPrincipal) =
        localServicesService.listMyBookings(principal.id)

    @PostMapping("/bookings")
    fun createBooking(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody body: CreateServiceBookingRequest,
    ): ServiceBookingCreatedResult = localServicesService.createBooking(
        userId = principal.id,
        serviceItemId = body.serviceItemId,
        specialistId = body.specialistId,
        slotStart = body.slotStart,
        slotEnd = body.slotEnd,
        idempotencyKey = body.idempotencyKey,
    )

    @PostMapping("/bookings/{bookingId}/complete")
    fun complete(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable bookingId: UUID,
        @RequestBody body: CompleteServiceBookingRequest,
    ) = localServicesService.completeBooking(principal.id, bookingId, body.code)
}
