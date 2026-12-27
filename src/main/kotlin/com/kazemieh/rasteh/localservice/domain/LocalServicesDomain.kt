package com.kazemieh.rasteh.localservice.domain

import java.time.OffsetDateTime

enum class ServicePricingType { FIXED, ESTIMATE, QUOTE_ONLY }

enum class ServiceBookingStatus {
    REQUESTED,
    ASSIGNED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED,
    DISPUTED,
}

object ServiceBookingStateMachine {
    private val transitions: Map<ServiceBookingStatus, Set<ServiceBookingStatus>> = mapOf(
        ServiceBookingStatus.REQUESTED to setOf(ServiceBookingStatus.ASSIGNED, ServiceBookingStatus.CANCELLED),
        ServiceBookingStatus.ASSIGNED to setOf(ServiceBookingStatus.IN_PROGRESS, ServiceBookingStatus.CANCELLED),
        ServiceBookingStatus.IN_PROGRESS to setOf(ServiceBookingStatus.COMPLETED, ServiceBookingStatus.DISPUTED),
        ServiceBookingStatus.COMPLETED to setOf(ServiceBookingStatus.DISPUTED),
        ServiceBookingStatus.CANCELLED to emptySet(),
        ServiceBookingStatus.DISPUTED to emptySet(),
    )

    fun canTransition(from: ServiceBookingStatus, to: ServiceBookingStatus): Boolean =
        transitions[from]?.contains(to) == true

    fun requireTransition(from: ServiceBookingStatus, to: ServiceBookingStatus) {
        require(canTransition(from, to)) { "Invalid service booking transition from $from to $to" }
    }
}

object TimeSlotOverlapChecker {
    fun overlaps(startA: OffsetDateTime, endA: OffsetDateTime, startB: OffsetDateTime, endB: OffsetDateTime): Boolean {
        require(endA.isAfter(startA)) { "Slot A end must be after start" }
        require(endB.isAfter(startB)) { "Slot B end must be after start" }
        return startA.isBefore(endB) && startB.isBefore(endA)
    }
}
