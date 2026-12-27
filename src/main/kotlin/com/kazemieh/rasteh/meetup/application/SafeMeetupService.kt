package com.kazemieh.rasteh.meetup.application

import com.kazemieh.rasteh.meetup.domain.HandoverStateMachine
import com.kazemieh.rasteh.meetup.domain.HandoverStatus
import com.kazemieh.rasteh.meetup.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

@Service
class SafeMeetupService(
    private val spotRepository: SafeMeetupSpotRepository,
    private val appointmentRepository: HandoverAppointmentRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional(readOnly = true)
    fun listVerifiedSpots(clusterId: Long): List<SafeMeetupSpotEntity> =
        spotRepository.findAllByClusterIdAndVerifiedTrueAndActiveTrueOrderByIdAsc(clusterId)

    @Transactional
    fun proposeAppointment(
        conversationId: Long,
        reservationId: Long?,
        spotId: Long,
        buyerUserId: Long,
        sellerUserId: Long,
        scheduledAt: OffsetDateTime,
        checklistJson: String = "[]",
    ): HandoverAppointmentEntity {
        val spot = spotRepository.findById(spotId)
            .orElseThrow { NoSuchElementException("MeetUp spot $spotId not found") }
        require(spot.verified && spot.active) { "Only verified active Safe MeetUp spots can be selected" }
        require(buyerUserId != sellerUserId) { "Buyer and seller must differ" }
        return appointmentRepository.save(
            HandoverAppointmentEntity(
                conversationId = conversationId,
                reservationId = reservationId,
                spotId = spotId,
                buyerUserId = buyerUserId,
                sellerUserId = sellerUserId,
                scheduledAt = scheduledAt,
                status = HandoverStatus.PROPOSED.name,
                checklistJson = checklistJson.ifBlank { "[]" },
                updatedAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional
    fun transitionAppointment(
        appointmentId: Long,
        actorUserId: Long,
        targetStatus: HandoverStatus,
    ): HandoverAppointmentEntity {
        val appt = appointmentRepository.findById(appointmentId)
            .orElseThrow { NoSuchElementException("Handover appointment $appointmentId not found") }
        if (actorUserId != appt.buyerUserId && actorUserId != appt.sellerUserId) {
            throw SecurityException("Only appointment participants can update handover status")
        }
        HandoverStateMachine.requireTransition(HandoverStatus.valueOf(appt.status), targetStatus)
        appt.status = targetStatus.name
        appt.updatedAt = OffsetDateTime.now(clock)
        return appointmentRepository.save(appt)
    }

    @Transactional(readOnly = true)
    fun listByConversation(conversationId: Long): List<HandoverAppointmentEntity> =
        appointmentRepository.findAllByConversationIdOrderByUpdatedAtDesc(conversationId)
}
