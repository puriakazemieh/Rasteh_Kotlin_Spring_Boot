package com.kazemieh.rasteh.workspace.persistence

import com.kazemieh.rasteh.workspace.domain.WorkspaceType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "workspace_audit_events")
class WorkspaceAuditEventEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) var workspace: WorkspaceType = WorkspaceType.ADMIN,
    @Column(name = "actor_user_id", nullable = false) var actorUserId: Long = 0,
    @Column(name = "shop_location_id") var shopLocationId: UUID? = null,
    @Column(nullable = false, length = 64) var action: String = "",
    @Column(columnDefinition = "text") var reason: String? = null,
    @Column(name = "detail_json", columnDefinition = "jsonb") var detailJson: String = "{}",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "agent_offline_drafts")
class AgentOfflineDraftEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "agent_user_id", nullable = false) var agentUserId: Long = 0,
    @Column(name = "cluster_id") var clusterId: UUID? = null,
    @Column(name = "client_idempotency_key", nullable = false, unique = true, length = 120) var clientIdempotencyKey: String = "",
    @Column(name = "shop_name", nullable = false, length = 180) var shopName: String = "",
    @Column(nullable = false, length = 24) var status: String = "SYNCED",
    @Column(name = "payload_json", columnDefinition = "jsonb") var payloadJson: String = "{}",
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

interface WorkspaceAuditEventRepository : JpaRepository<WorkspaceAuditEventEntity, UUID> {
    fun findAllByOrderByCreatedAtDesc(pageable: Pageable): Page<WorkspaceAuditEventEntity>
}

interface AgentOfflineDraftRepository : JpaRepository<AgentOfflineDraftEntity, UUID> {
    fun findByClientIdempotencyKey(key: String): AgentOfflineDraftEntity?
    fun countByAgentUserIdAndStatus(agentUserId: Long, status: String): Long
}
