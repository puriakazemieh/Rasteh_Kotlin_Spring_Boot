package com.kazemieh.rasteh.pilot.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "pilot_analytics_events")
class PilotAnalyticsEventEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "schema_version", nullable = false) var schemaVersion: Int = 1,
    @Column(name = "event_type", nullable = false, length = 64) var eventType: String = "",
    @Column(name = "actor_hash", nullable = false, length = 128) var actorHash: String = "",
    @Column(name = "cluster_id") var clusterId: Long? = null,
    @Column(name = "shop_location_id") var shopLocationId: Long? = null,
    @Column(name = "purpose", nullable = false, length = 48) var purpose: String = "PRODUCT_ANALYTICS",
    @Column(name = "consent_granted", nullable = false) var consentGranted: Boolean = false,
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128) var idempotencyKey: String = "",
    @Column(name = "occurred_at", nullable = false) var occurredAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "verified_local_outcomes")
class VerifiedLocalOutcomeEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "week_key", nullable = false, length = 16) var weekKey: String = "",
    @Column(name = "consumer_hash", nullable = false, length = 128) var consumerHash: String = "",
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "cluster_id", nullable = false) var clusterId: Long = 0,
    @Column(name = "outcome_type", nullable = false, length = 48) var outcomeType: String = "",
    @Column(name = "reference_id", nullable = false, length = 128) var referenceId: String = "",
    @Column(name = "occurred_at", nullable = false) var occurredAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "pilot_experiments")
class PilotExperimentEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "experiment_key", nullable = false, unique = true, length = 96) var experimentKey: String = "",
    @Column(name = "hypothesis", nullable = false, columnDefinition = "TEXT") var hypothesis: String = "",
    @Column(name = "primary_metric", nullable = false, length = 96) var primaryMetric: String = "",
    @Column(name = "guardrail_metric", nullable = false, length = 96) var guardrailMetric: String = "",
    @Column(name = "exposure_cap_percent", nullable = false) var exposureCapPercent: Int = 20,
    @Column(name = "status", nullable = false, length = 24) var status: String = "DRAFT",
    @Column(name = "stop_rule", nullable = false, columnDefinition = "TEXT") var stopRule: String = "",
    @Column(name = "decision_note", nullable = false, columnDefinition = "TEXT") var decisionNote: String = "",
    @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

interface PilotAnalyticsEventRepository : JpaRepository<PilotAnalyticsEventEntity, Long> {
    fun findByIdempotencyKey(idempotencyKey: String): PilotAnalyticsEventEntity?
}

interface VerifiedLocalOutcomeRepository : JpaRepository<VerifiedLocalOutcomeEntity, Long> {
    fun findAllByClusterIdAndWeekKey(clusterId: Long, weekKey: String): List<VerifiedLocalOutcomeEntity>
    fun existsByWeekKeyAndConsumerHashAndShopLocationId(weekKey: String, consumerHash: String, shopLocationId: Long): Boolean
}

interface PilotExperimentRepository : JpaRepository<PilotExperimentEntity, Long>
