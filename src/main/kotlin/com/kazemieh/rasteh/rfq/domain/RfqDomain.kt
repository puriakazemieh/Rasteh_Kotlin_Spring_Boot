package com.kazemieh.rasteh.rfq.domain

enum class RfqStatus { OPEN, QUOTED, ACCEPTED, EXPIRED, CANCELLED }

enum class RfqQuoteStatus { SUBMITTED, ACCEPTED, DECLINED, EXPIRED }

object RfqStateMachine {
    private val transitions: Map<RfqStatus, Set<RfqStatus>> = mapOf(
        RfqStatus.OPEN to setOf(RfqStatus.QUOTED, RfqStatus.CANCELLED, RfqStatus.EXPIRED),
        RfqStatus.QUOTED to setOf(RfqStatus.ACCEPTED, RfqStatus.CANCELLED, RfqStatus.EXPIRED),
        RfqStatus.ACCEPTED to emptySet(),
        RfqStatus.EXPIRED to emptySet(),
        RfqStatus.CANCELLED to emptySet(),
    )

    fun canTransition(from: RfqStatus, to: RfqStatus): Boolean =
        transitions[from]?.contains(to) == true

    fun requireTransition(from: RfqStatus, to: RfqStatus) {
        require(canTransition(from, to)) { "Invalid RFQ transition from $from to $to" }
    }

    fun requireNotSelfQuote(requesterUserId: Long, responderUserId: Long) {
        require(requesterUserId != responderUserId) {
            "A user cannot submit a merchant quote on their own RFQ"
        }
    }
}
