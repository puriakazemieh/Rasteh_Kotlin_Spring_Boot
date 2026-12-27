package com.kazemieh.rasteh.workspace.application

import com.kazemieh.rasteh.workspace.domain.WorkspaceCapability
import com.kazemieh.rasteh.workspace.domain.WorkspaceCapabilityGuard
import com.kazemieh.rasteh.workspace.domain.WorkspaceType
import com.kazemieh.rasteh.workspace.persistence.AgentOfflineDraftEntity
import com.kazemieh.rasteh.workspace.persistence.AgentOfflineDraftRepository
import com.kazemieh.rasteh.workspace.persistence.WorkspaceAuditEventEntity
import com.kazemieh.rasteh.workspace.persistence.WorkspaceAuditEventRepository
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.util.UUID

data class VendorShopSummary(
    val shopLocationId: String,
    val name: String,
    val cityId: Long?,
    val clusterId: String?,
)

data class VendorTodayProjection(
    val shopLocationId: String,
    val activeOffersCount: Long,
    val staleOffersCount: Long,
    val pendingReservationsCount: Long,
    val capabilities: Set<WorkspaceCapability>,
)

data class AgentWorkspaceSummary(
    val syncedDraftsCount: Long,
    val conflictDraftsCount: Long,
    val pendingClaimDraftsCount: Long,
    val capabilities: Set<WorkspaceCapability>,
)

data class AdminExceptionQueueProjection(
    val openReportsCount: Long,
    val pendingApplicationsCount: Long,
    val staleOffersCount: Long,
    val pendingMergesCount: Long,
    val capabilities: Set<WorkspaceCapability>,
)

data class WorkspaceAuditPage(
    val items: List<WorkspaceAuditEventView>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
)

data class WorkspaceAuditEventView(
    val id: String,
    val workspace: String,
    val actorUserId: Long,
    val shopLocationId: String?,
    val action: String,
    val reason: String?,
    val createdAt: OffsetDateTime?,
)

@Service
class WorkspaceService(
    private val jdbc: NamedParameterJdbcTemplate,
    private val auditRepository: WorkspaceAuditEventRepository,
    private val agentDraftRepository: AgentOfflineDraftRepository,
) {
    fun listVendorShops(actorUserId: Long): List<VendorShopSummary> {
        val sql = """
            SELECT s.id, s.name, s.city_id, s.cluster_id
            FROM shop_locations_v1 s
            JOIN merchant_organizations m ON m.id = s.merchant_organization_id
            WHERE m.owner_user_id = :userId
            ORDER BY s.name ASC
        """.trimIndent()
        return jdbc.query(sql, MapSqlParameterSource("userId", actorUserId)) { rs, _ ->
            VendorShopSummary(
                shopLocationId = rs.getString("id"),
                name = rs.getString("name"),
                cityId = rs.getObject("city_id")?.let { (it as Number).toLong() },
                clusterId = rs.getString("cluster_id"),
            )
        }
    }

    fun getVendorToday(actorUserId: Long, shopLocationId: UUID): VendorTodayProjection {
        val owned = jdbc.queryForObject(
            """
            SELECT COUNT(*) FROM shop_locations_v1 s
            JOIN merchant_organizations m ON m.id = s.merchant_organization_id
            WHERE s.id = :shopId AND m.owner_user_id = :userId
            """.trimIndent(),
            MapSqlParameterSource().addValue("shopId", shopLocationId).addValue("userId", actorUserId),
            Long::class.java,
        ) ?: 0L
        if (owned == 0L) {
            throw SecurityException("Access denied: user does not own shop $shopLocationId")
        }

        val activeOffers = countLong(
            "SELECT COUNT(*) FROM shop_offers WHERE shop_location_id = :shopId AND active = TRUE",
            MapSqlParameterSource("shopId", shopLocationId),
        )
        val staleOffers = countLong(
            "SELECT COUNT(*) FROM shop_offers WHERE shop_location_id = :shopId AND active = TRUE AND stale = TRUE",
            MapSqlParameterSource("shopId", shopLocationId),
        )
        val pendingReservations = countLong(
            "SELECT COUNT(*) FROM quote_reservations WHERE shop_location_id = :shopId AND status IN ('REQUESTED', 'QUOTED')",
            MapSqlParameterSource("shopId", shopLocationId),
        )

        return VendorTodayProjection(
            shopLocationId = shopLocationId.toString(),
            activeOffersCount = activeOffers,
            staleOffersCount = staleOffers,
            pendingReservationsCount = pendingReservations,
            capabilities = WorkspaceCapabilityGuard.capabilitiesFor(WorkspaceType.VENDOR),
        )
    }

    @Transactional
    fun syncAgentDraft(
        agentUserId: Long,
        clusterId: UUID?,
        clientIdempotencyKey: String,
        shopName: String,
        payloadJson: String = "{}",
    ): AgentOfflineDraftEntity {
        val cleanKey = clientIdempotencyKey.trim()
        require(cleanKey.isNotEmpty()) { "clientIdempotencyKey must not be blank" }
        require(shopName.isNotBlank()) { "shopName must not be blank" }

        agentDraftRepository.findByClientIdempotencyKey(cleanKey)?.let { existing ->
            return existing
        }

        val saved = agentDraftRepository.save(
            AgentOfflineDraftEntity(
                agentUserId = agentUserId,
                clusterId = clusterId,
                clientIdempotencyKey = cleanKey.take(120),
                shopName = shopName.trim().take(180),
                status = "SYNCED",
                payloadJson = payloadJson.ifBlank { "{}" },
            ),
        )
        auditRepository.save(
            WorkspaceAuditEventEntity(
                workspace = WorkspaceType.AGENT,
                actorUserId = agentUserId,
                action = "AGENT_DRAFT_SYNCED",
                detailJson = "{}",
            ),
        )
        return saved
    }

    fun getAgentSummary(agentUserId: Long): AgentWorkspaceSummary = AgentWorkspaceSummary(
        syncedDraftsCount = agentDraftRepository.countByAgentUserIdAndStatus(agentUserId, "SYNCED"),
        conflictDraftsCount = agentDraftRepository.countByAgentUserIdAndStatus(agentUserId, "CONFLICT"),
        pendingClaimDraftsCount = agentDraftRepository.countByAgentUserIdAndStatus(agentUserId, "PENDING_CLAIM"),
        capabilities = WorkspaceCapabilityGuard.capabilitiesFor(WorkspaceType.AGENT),
    )

    fun getAdminExceptionQueue(): AdminExceptionQueueProjection = AdminExceptionQueueProjection(
        openReportsCount = countLong("SELECT COUNT(*) FROM moderation_reports WHERE status = 'OPEN'", MapSqlParameterSource()),
        pendingApplicationsCount = countLong("SELECT COUNT(*) FROM shop_applications WHERE status IN ('SUBMITTED', 'UNDER_REVIEW', 'APPEALED')", MapSqlParameterSource()),
        staleOffersCount = countLong("SELECT COUNT(*) FROM shop_offers WHERE active = TRUE AND stale = TRUE", MapSqlParameterSource()),
        pendingMergesCount = countLong("SELECT COUNT(*) FROM catalog_merge_queue WHERE status = 'PENDING'", MapSqlParameterSource()),
        capabilities = WorkspaceCapabilityGuard.capabilitiesFor(WorkspaceType.ADMIN),
    )

    @Transactional
    fun recordAdminAction(
        adminUserId: Long,
        action: String,
        reason: String?,
        shopLocationId: UUID? = null,
    ): WorkspaceAuditEventEntity {
        val validatedReason = WorkspaceCapabilityGuard.requireAdminReason(reason)
        val cleanAction = action.trim().uppercase().take(64)
        require(cleanAction.isNotEmpty()) { "action must not be blank" }
        return auditRepository.save(
            WorkspaceAuditEventEntity(
                workspace = WorkspaceType.ADMIN,
                actorUserId = adminUserId,
                shopLocationId = shopLocationId,
                action = cleanAction,
                reason = validatedReason,
            ),
        )
    }

    fun listAuditEvents(page: Int = 0, size: Int = 20): WorkspaceAuditPage {
        val safePage = page.coerceAtLeast(0)
        val safeSize = size.coerceIn(1, 50)
        val result = auditRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(safePage, safeSize))
        return WorkspaceAuditPage(
            items = result.content.map {
                WorkspaceAuditEventView(
                    id = it.id.toString(),
                    workspace = it.workspace.name,
                    actorUserId = it.actorUserId,
                    shopLocationId = it.shopLocationId?.toString(),
                    action = it.action,
                    reason = it.reason,
                    createdAt = it.createdAt,
                )
            },
            page = result.number,
            size = result.size,
            totalElements = result.totalElements,
            totalPages = result.totalPages,
        )
    }

    private fun countLong(sql: String, params: MapSqlParameterSource): Long =
        jdbc.queryForObject(sql, params, Long::class.java) ?: 0L
}
