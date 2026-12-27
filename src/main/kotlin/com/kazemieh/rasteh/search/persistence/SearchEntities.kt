package com.kazemieh.rasteh.search.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "search_brand_aliases")
class SearchBrandAliasEntity(
    @Id @Column(name = "alias_normalized", length = 120) var aliasNormalized: String = "",
    @Column(name = "canonical_term", nullable = false, length = 120) var canonicalTerm: String = "",
    @Column(nullable = false) var active: Boolean = true,
    @Column(columnDefinition = "text") var note: String? = null,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "search_events")
class SearchEventEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "query_normalized", nullable = false, length = 200) var queryNormalized: String = "",
    @Column(name = "entity_type", nullable = false, length = 16) var entityType: String = "ALL",
    @Column(name = "result_count", nullable = false) var resultCount: Int = 0,
    @Column(name = "zero_result", nullable = false) var zeroResult: Boolean = false,
    @Column(name = "city_id") var cityId: Long? = null,
    @Column(name = "cluster_id") var clusterId: UUID? = null,
    @Column(name = "clicked_entity_id", length = 120) var clickedEntityId: String? = null,
    @Column(nullable = false, length = 32) var intent: String = "SEARCH",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

interface SearchBrandAliasRepository : JpaRepository<SearchBrandAliasEntity, String> {
    fun findAllByActiveTrue(): List<SearchBrandAliasEntity>
}

interface SearchEventRepository : JpaRepository<SearchEventEntity, UUID>
