package com.kazemieh.rasteh.discovery.persistence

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
@Table(name = "saved_searches")
class SavedSearchEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) var userId: Long = 0L,
    @Column(name = "query_raw", nullable = false, length = 200) var queryRaw: String = "",
    @Column(name = "query_normalized", nullable = false, length = 200) var queryNormalized: String = "",
    @Column(name = "city_id") var cityId: Long? = null,
    @Column(name = "cluster_id") var clusterId: UUID? = null,
    @Column(name = "max_price_minor_units") var maxPriceMinorUnits: Long? = null,
    @Column(name = "min_price_minor_units") var minPriceMinorUnits: Long? = null,
    @Column(name = "category_id") var categoryId: Long? = null,
    @Column(name = "sort_key") var sort: String? = null,
    @Column(name = "fresh_only", nullable = false) var freshOnly: Boolean = false,
    @Column(name = "condition_key", length = 20) var condition: String? = null,
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(name = "neighborhood_ids", nullable = false, columnDefinition = "jsonb")
    var neighborhoodIds: List<UUID> = emptyList(),
    @Column(name = "filter_version", nullable = false) var filterVersion: Int = 0,
    @Column(name = "notify_enabled", nullable = false) var notifyEnabled: Boolean = true,
    @Column(name = "last_notified_at") var lastNotifiedAt: OffsetDateTime? = null,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

interface SavedSearchRepository : JpaRepository<SavedSearchEntity, UUID> {
    fun countByUserId(userId: Long): Long
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<SavedSearchEntity>
    fun findAllByNotifyEnabledTrue(): List<SavedSearchEntity>
}
