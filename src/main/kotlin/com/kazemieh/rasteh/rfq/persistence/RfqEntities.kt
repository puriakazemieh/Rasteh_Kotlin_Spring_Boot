package com.kazemieh.rasteh.rfq.persistence

import com.kazemieh.rasteh.rfq.domain.RfqQuoteStatus
import com.kazemieh.rasteh.rfq.domain.RfqStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.LockModeType
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "rfq_requests")
class RfqRequestEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) var userId: Long = 0L,
    @Column(name = "city_id") var cityId: Long? = null,
    @Column(name = "cluster_id") var clusterId: UUID? = null,
    @Column(name = "category_id") var categoryId: Long? = null,
    @Column(nullable = false, length = 180) var title: String = "",
    @Column(columnDefinition = "text") var description: String? = null,
    @Column(nullable = false) var quantity: Int = 1,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var status: RfqStatus = RfqStatus.OPEN,
    @Column(name = "accepted_quote_id") var acceptedQuoteId: UUID? = null,
    @Column(name = "expires_at", nullable = false) var expiresAt: OffsetDateTime = OffsetDateTime.now().plusHours(48),
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 120) var idempotencyKey: String = "",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "rfq_quotes")
class RfqQuoteEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "rfq_id", nullable = false) var rfqId: UUID = UUID.randomUUID(),
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: UUID = UUID.randomUUID(),
    @Column(name = "responder_user_id", nullable = false) var responderUserId: Long = 0L,
    @Column(name = "price_minor_units", nullable = false) var priceMinorUnits: Long = 0L,
    @Column(name = "shipping_minor_units", nullable = false) var shippingMinorUnits: Long = 0L,
    @Column(nullable = false, length = 3) var currency: String = "IRR",
    @Column(name = "availability_note", columnDefinition = "text") var availabilityNote: String? = null,
    @Column(name = "valid_until", nullable = false) var validUntil: OffsetDateTime = OffsetDateTime.now().plusHours(24),
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var status: RfqQuoteStatus = RfqQuoteStatus.SUBMITTED,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

interface RfqRequestRepository : JpaRepository<RfqRequestEntity, UUID> {
    fun findByIdempotencyKey(key: String): RfqRequestEntity?
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<RfqRequestEntity>
    fun findAllByClusterIdAndStatusInOrderByCreatedAtDesc(clusterId: UUID, statuses: List<RfqStatus>): List<RfqRequestEntity>
    fun findAllByStatusInAndExpiresAtBefore(statuses: List<RfqStatus>, now: OffsetDateTime): List<RfqRequestEntity>
    @Lock(LockModeType.PESSIMISTIC_WRITE) fun findLockedById(id: UUID): RfqRequestEntity?
}

interface RfqQuoteRepository : JpaRepository<RfqQuoteEntity, UUID> {
    fun findByRfqIdAndShopLocationId(rfqId: UUID, shopLocationId: UUID): RfqQuoteEntity?
    fun findAllByRfqIdOrderByPriceMinorUnitsAsc(rfqId: UUID): List<RfqQuoteEntity>
}
