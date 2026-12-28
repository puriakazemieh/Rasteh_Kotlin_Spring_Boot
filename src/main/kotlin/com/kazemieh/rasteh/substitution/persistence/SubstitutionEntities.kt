package com.kazemieh.rasteh.substitution.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "order_substitution_preferences")
class OrderSubstitutionPreferenceEntity(
    @Id @Column(name = "order_id", nullable = false) var orderId: Long = 0,
    @Column(name = "buyer_user_id", nullable = false) var buyerUserId: Long = 0,
    @Column(name = "policy", nullable = false, length = 40) var policy: String = "ASK_BUYER",
)

@Entity
@Table(name = "substitution_proposals")
class SubstitutionProposalEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "order_id", nullable = false) var orderId: Long = 0,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "original_offer_id", nullable = false) var originalOfferId: Long = 0,
    @Column(name = "proposed_offer_id", nullable = false) var proposedOfferId: Long = 0,
    @Column(name = "proposed_title_fa", nullable = false, length = 200) var proposedTitleFa: String = "",
    @Column(name = "original_price_minor_units", nullable = false) var originalPriceMinorUnits: Long = 0,
    @Column(name = "proposed_price_minor_units", nullable = false) var proposedPriceMinorUnits: Long = 0,
    @Column(name = "price_delta_minor_units", nullable = false) var priceDeltaMinorUnits: Long = 0,
    @Column(name = "status", nullable = false, length = 24) var status: String = "PENDING",
    @Column(name = "expires_at", nullable = false) var expiresAt: OffsetDateTime = OffsetDateTime.now(),
    @Column(name = "decided_at") var decidedAt: OffsetDateTime? = null,
    @Column(name = "created_at", nullable = false) var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

interface OrderSubstitutionPreferenceRepository : JpaRepository<OrderSubstitutionPreferenceEntity, Long>

interface SubstitutionProposalRepository : JpaRepository<SubstitutionProposalEntity, Long> {
    fun findAllByOrderIdOrderByCreatedAtDesc(orderId: Long): List<SubstitutionProposalEntity>
    fun findAllByStatusAndExpiresAtBefore(status: String, now: OffsetDateTime): List<SubstitutionProposalEntity>
}
