package com.kazemieh.rasteh.pilot.api

import com.kazemieh.rasteh.pilot.application.PilotAnalyticsService
import com.kazemieh.rasteh.pilot.domain.WvloWeeklyReport
import com.kazemieh.rasteh.pilot.persistence.PilotExperimentEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

data class RecordPilotEventRequest(
    val schemaVersion: Int = 1,
    val eventType: String,
    val actorHash: String,
    val clusterId: Long? = null,
    val shopLocationId: Long? = null,
    val purpose: String = "PRODUCT_ANALYTICS",
    val consentGranted: Boolean,
    val idempotencyKey: String,
)

@RestController
@RequestMapping("/api/v1")
class PilotAnalyticsController(
    private val service: PilotAnalyticsService,
) {
    @PostMapping("/pilot/events")
    fun recordEvent(@RequestBody req: RecordPilotEventRequest): Map<String, Any> {
        val saved = service.recordEvent(
            req.schemaVersion, req.eventType, req.actorHash, req.clusterId,
            req.shopLocationId, req.purpose, req.consentGranted, req.idempotencyKey,
        )
        return mapOf("id" to (saved.id ?: 0L), "idempotencyKey" to saved.idempotencyKey)
    }

    @GetMapping("/admin/pilot/wvlo")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERADMIN')")
    fun getWeeklyWvlo(
        @RequestParam clusterId: Long,
        @RequestParam weekKey: String,
    ): WvloWeeklyReport =
        service.getWeeklyWvloReport(clusterId, weekKey)

    @GetMapping("/admin/pilot/experiments")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERADMIN')")
    fun listExperiments(): List<PilotExperimentEntity> =
        service.listExperiments()
}
