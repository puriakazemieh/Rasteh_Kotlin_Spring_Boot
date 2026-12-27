package com.kazemieh.rasteh.pilot.application

import com.kazemieh.rasteh.pilot.domain.*
import com.kazemieh.rasteh.pilot.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

@Service
class PilotAnalyticsService(
    private val eventRepository: PilotAnalyticsEventRepository,
    private val outcomeRepository: VerifiedLocalOutcomeRepository,
    private val experimentRepository: PilotExperimentRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional
    fun recordEvent(
        schemaVersion: Int,
        eventType: String,
        actorHash: String,
        clusterId: Long?,
        shopLocationId: Long?,
        purpose: String,
        consentGranted: Boolean,
        idempotencyKey: String,
    ): PilotAnalyticsEventEntity {
        PilotAnalyticsValidator.validateEvent(schemaVersion, eventType, actorHash, consentGranted, idempotencyKey)
        eventRepository.findByIdempotencyKey(idempotencyKey)?.let { return it }
        return eventRepository.save(
            PilotAnalyticsEventEntity(
                schemaVersion = schemaVersion,
                eventType = eventType.trim(),
                actorHash = actorHash.trim(),
                clusterId = clusterId,
                shopLocationId = shopLocationId,
                purpose = purpose.trim().ifBlank { "PRODUCT_ANALYTICS" },
                consentGranted = true,
                idempotencyKey = idempotencyKey.trim(),
                occurredAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional
    fun recordVerifiedOutcome(
        weekKey: String,
        consumerHash: String,
        shopLocationId: Long,
        clusterId: Long,
        outcomeType: VerifiedOutcomeType,
        referenceId: String,
    ): Boolean {
        PilotAnalyticsValidator.validateEvent(1, outcomeType.name, consumerHash, true, referenceId)
        if (outcomeRepository.existsByWeekKeyAndConsumerHashAndShopLocationId(weekKey, consumerHash, shopLocationId)) {
            return false // already counted in WVLO for this (consumer, shop, week)
        }
        outcomeRepository.save(
            VerifiedLocalOutcomeEntity(
                weekKey = weekKey,
                consumerHash = consumerHash,
                shopLocationId = shopLocationId,
                clusterId = clusterId,
                outcomeType = outcomeType.name,
                referenceId = referenceId,
                occurredAt = OffsetDateTime.now(clock),
            ),
        )
        return true
    }

    @Transactional(readOnly = true)
    fun getWeeklyWvloReport(clusterId: Long, weekKey: String): WvloWeeklyReport {
        val rows = outcomeRepository.findAllByClusterIdAndWeekKey(clusterId, weekKey)
            .map { OutcomeRecord(it.weekKey, it.consumerHash, it.shopLocationId, VerifiedOutcomeType.valueOf(it.outcomeType)) }
        return WvloCalculator.computeWeekly(clusterId, weekKey, rows)
    }

    @Transactional(readOnly = true)
    fun listExperiments(): List<PilotExperimentEntity> =
        experimentRepository.findAll()
}
