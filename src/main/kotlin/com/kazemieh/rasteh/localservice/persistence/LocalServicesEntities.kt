package com.kazemieh.rasteh.localservice.persistence

import com.kazemieh.rasteh.localservice.domain.ServiceBookingStatus
import com.kazemieh.rasteh.localservice.domain.ServicePricingType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "service_catalog_items")
class ServiceCatalogItemEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "category_id") var categoryId: Long? = null,
    @Column(nullable = false, length = 180) var title: String = "",
    @Column(columnDefinition = "text") var description: String? = null,
    @Column(name = "base_tariff_minor_units", nullable = false) var baseTariffMinorUnits: Long = 0L,
    @Column(nullable = false, length = 3) var currency: String = "IRR",
    @Enumerated(EnumType.STRING) @Column(name = "pricing_type", nullable = false, length = 16) var pricingType: ServicePricingType = ServicePricingType.ESTIMATE,
    @Column(name = "warranty_days", nullable = false) var warrantyDays: Int = 7,
    @Column(nullable = false) var active: Boolean = true,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "specialist_profiles")
class SpecialistProfileEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false, unique = true) var userId: Long = 0L,
    @Column(name = "shop_location_id") var shopLocationId: UUID? = null,
    @Column(name = "display_name", nullable = false, length = 180) var displayName: String = "",
    @Column(nullable = false) var verified: Boolean = false,
    @Column(name = "skills_json", columnDefinition = "jsonb") var skillsJson: String = "[]",
    @Column(name = "service_areas_json", columnDefinition = "jsonb") var serviceAreasJson: String = "[]",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "service_bookings")
class ServiceBookingEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) var userId: Long = 0L,
    @Column(name = "service_item_id", nullable = false) var serviceItemId: UUID = UUID.randomUUID(),
    @Column(name = "specialist_id", nullable = false) var specialistId: UUID = UUID.randomUUID(),
    @Column(name = "slot_start", nullable = false) var slotStart: OffsetDateTime = OffsetDateTime.now(),
    @Column(name = "slot_end", nullable = false) var slotEnd: OffsetDateTime = OffsetDateTime.now().plusHours(2),
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var status: ServiceBookingStatus = ServiceBookingStatus.REQUESTED,
    @Column(name = "estimated_minor_units", nullable = false) var estimatedMinorUnits: Long = 0L,
    @Column(nullable = false, length = 3) var currency: String = "IRR",
    @Column(name = "completion_code_hash", length = 64) var completionCodeHash: String? = null,
    @Column(name = "completion_code_used_at") var completionCodeUsedAt: OffsetDateTime? = null,
    @Column(name = "warranty_until") var warrantyUntil: OffsetDateTime? = null,
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 120) var idempotencyKey: String = "",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

interface ServiceCatalogItemRepository : JpaRepository<ServiceCatalogItemEntity, UUID> {
    fun findAllByActiveTrueOrderByTitleAsc(): List<ServiceCatalogItemEntity>
}

interface SpecialistProfileRepository : JpaRepository<SpecialistProfileEntity, UUID> {
    fun findAllByVerifiedTrueOrderByDisplayNameAsc(): List<SpecialistProfileEntity>
}

interface ServiceBookingRepository : JpaRepository<ServiceBookingEntity, UUID> {
    fun findByIdempotencyKey(key: String): ServiceBookingEntity?
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<ServiceBookingEntity>
    fun findAllBySpecialistIdAndStatusIn(specialistId: UUID, statuses: List<ServiceBookingStatus>): List<ServiceBookingEntity>
}
