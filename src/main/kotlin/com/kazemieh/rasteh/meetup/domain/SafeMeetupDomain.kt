package com.kazemieh.rasteh.meetup.domain

enum class HandoverStatus {
    PROPOSED,
    CONFIRMED,
    BUYER_ARRIVED,
    COMPLETED,
    CANCELLED,
}

object HandoverStateMachine {
    private val transitions = mapOf(
        HandoverStatus.PROPOSED to setOf(HandoverStatus.CONFIRMED, HandoverStatus.CANCELLED),
        HandoverStatus.CONFIRMED to setOf(HandoverStatus.BUYER_ARRIVED, HandoverStatus.COMPLETED, HandoverStatus.CANCELLED),
        HandoverStatus.BUYER_ARRIVED to setOf(HandoverStatus.COMPLETED, HandoverStatus.CANCELLED),
        HandoverStatus.COMPLETED to emptySet(),
        HandoverStatus.CANCELLED to emptySet(),
    )

    fun requireTransition(from: HandoverStatus, to: HandoverStatus) {
        require(transitions[from]?.contains(to) == true) {
            "Invalid handover transition from $from to $to"
        }
    }
}
