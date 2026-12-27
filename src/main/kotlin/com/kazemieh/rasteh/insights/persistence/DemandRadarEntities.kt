package com.kazemieh.rasteh.insights.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository

@Entity
@Table(name = "local_demand_signals")
class LocalDemandSignalEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "city_id", nullable = false) var cityId: Long = 0,
    @Column(name = "cluster_id", nullable = false) var clusterId: Long = 0,
    @Column(name = "normalized_query", nullable = false, length = 180) var normalizedQuery: String = "",
    @Column(name = "search_count", nullable = false) var searchCount: Int = 0,
    @Column(name = "zero_result_count", nullable = false) var zeroResultCount: Int = 0,
    @Column(name = "window_date", nullable = false, length = 16) var windowDate: String = "",
)

interface LocalDemandSignalRepository : JpaRepository<LocalDemandSignalEntity, Long> {
    fun findAllByClusterIdAndSearchCountGreaterThanEqualOrderByZeroResultCountDesc(
        clusterId: Long,
        minSearchCount: Int,
    ): List<LocalDemandSignalEntity>
}
