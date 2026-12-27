package com.kazemieh.rasteh.pricing.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "offer_price_history")
class OfferPriceHistoryEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "offer_id", nullable = false) var offerId: UUID = UUID.randomUUID(),
    @Column(name = "product_id", nullable = false) var productId: UUID = UUID.randomUUID(),
    @Column(name = "price_minor_units", nullable = false) var priceMinorUnits: Long = 0L,
    @Column(nullable = false, length = 3) var currency: String = "IRR",
    @Column(name = "recorded_at", nullable = false) var recordedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "price_drop_alerts")
class PriceDropAlertEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) var userId: Long = 0L,
    @Column(name = "product_id", nullable = false) var productId: UUID = UUID.randomUUID(),
    @Column(name = "target_price_minor_units", nullable = false) var targetPriceMinorUnits: Long = 1L,
    @Column(nullable = false, length = 3) var currency: String = "IRR",
    @Column(nullable = false) var active: Boolean = true,
    @Column(name = "last_triggered_at") var lastTriggeredAt: OffsetDateTime? = null,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

interface OfferPriceHistoryRepository : JpaRepository<OfferPriceHistoryEntity, UUID> {
    fun findAllByProductIdAndRecordedAtAfterOrderByRecordedAtAsc(
        productId: UUID,
        since: OffsetDateTime,
    ): List<OfferPriceHistoryEntity>
}

interface PriceDropAlertRepository : JpaRepository<PriceDropAlertEntity, UUID> {
    fun findByUserIdAndProductId(userId: Long, productId: UUID): PriceDropAlertEntity?
    fun findAllByUserIdAndActiveTrueOrderByCreatedAtDesc(userId: Long): List<PriceDropAlertEntity>
    fun findAllByProductIdAndActiveTrueAndTargetPriceMinorUnitsGreaterThanEqual(
        productId: UUID,
        currentPriceMinorUnits: Long,
    ): List<PriceDropAlertEntity>
}
