package com.kazemieh.rasteh.meetup.api

import com.kazemieh.rasteh.meetup.application.SafeMeetupService
import com.kazemieh.rasteh.meetup.domain.HandoverStatus
import com.kazemieh.rasteh.meetup.persistence.HandoverAppointmentEntity
import com.kazemieh.rasteh.meetup.persistence.SafeMeetupSpotEntity
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime

data class ProposeHandoverRequest(
    val conversationId: Long,
    val reservationId: Long? = null,
    val spotId: Long,
    val sellerUserId: Long,
    val scheduledAt: OffsetDateTime,
    val checklistJson: String = "[]",
)

data class TransitionHandoverRequest(val targetStatus: HandoverStatus)

@RestController
@RequestMapping("/api/v1")
class SafeMeetupController(
    private val service: SafeMeetupService,
) {
    @GetMapping("/clusters/{clusterId}/safe-meetup-spots")
    fun listSpots(@PathVariable clusterId: Long): List<SafeMeetupSpotEntity> =
        service.listVerifiedSpots(clusterId)

    @PostMapping("/handovers")
    fun propose(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: ProposeHandoverRequest,
    ): HandoverAppointmentEntity =
        service.proposeAppointment(
            conversationId = req.conversationId,
            reservationId = req.reservationId,
            spotId = req.spotId,
            buyerUserId = principal.id,
            sellerUserId = req.sellerUserId,
            scheduledAt = req.scheduledAt,
            checklistJson = req.checklistJson,
        )

    @PostMapping("/handovers/{appointmentId}/transition")
    fun transition(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable appointmentId: Long,
        @RequestBody req: TransitionHandoverRequest,
    ): HandoverAppointmentEntity =
        service.transitionAppointment(appointmentId, principal.id, req.targetStatus)

    @GetMapping("/handovers/conversation/{conversationId}")
    fun listByConversation(@PathVariable conversationId: Long): List<HandoverAppointmentEntity> =
        service.listByConversation(conversationId)
}
