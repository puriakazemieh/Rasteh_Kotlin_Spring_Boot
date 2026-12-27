package com.kazemieh.rasteh.meetup.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "safe_meetup_spots")
class SafeMeetupSpotEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "cluster_id", nullable = false) var clusterId: Long = 0,
    @Column(name = "title_fa", nullable = false, length = 180) var titleFa: String = "",
    @Column(name = "address_hint", nullable = false, length = 255) var addressHint: String = "",
    @Column(name = "latitude", nullable = false) var latitude: Double = 0.0,
    @Column(name = "longitude", nullable = false) var longitude: Double = 0.0,
    @Column(name = "has_cctv", nullable = false) var hasCctv: Boolean = false,
    @Column(name = "has_security_desk", nullable = false) var hasSecurityDesk: Boolean = false,
    @Column(name = "active_hours_fa", nullable = false, length = 120) var activeHoursFa: String = "",
    @Column(name = "verified", nullable = false) var verified: Boolean = false,
    @Column(name = "active", nullable = false) var active: Boolean = true,
)

@Entity
@Table(name = "handover_appointments")
class HandoverAppointmentEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "conversation_id", nullable = false) var conversationId: Long = 0,
    @Column(name = "reservation_id") var reservationId: Long? = null,
    @Column(name = "spot_id", nullable = false) var spotId: Long = 0,
    @Column(name = "buyer_user_id", nullable = false) var buyerUserId: Long = 0,
    @Column(name = "seller_user_id", nullable = false) var sellerUserId: Long = 0,
    @Column(name = "scheduled_at", nullable = false) var scheduledAt: OffsetDateTime = OffsetDateTime.now(),
    @Column(name = "status", nullable = false, length = 24) var status: String = "PROPOSED",
    @Column(name = "checklist_json", nullable = false, columnDefinition = "TEXT") var checklistJson: String = "[]",
    @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

interface SafeMeetupSpotRepository : JpaRepository<SafeMeetupSpotEntity, Long> {
    fun findAllByClusterIdAndVerifiedTrueAndActiveTrueOrderByIdAsc(clusterId: Long): List<SafeMeetupSpotEntity>
}

interface HandoverAppointmentRepository : JpaRepository<HandoverAppointmentEntity, Long> {
    fun findAllByConversationIdOrderByUpdatedAtDesc(conversationId: Long): List<HandoverAppointmentEntity>
}
