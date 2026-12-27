package com.kazemieh.rasteh.workspace.domain

enum class WorkspaceType { VENDOR, AGENT, ADMIN }

enum class WorkspaceCapability {
    VENDOR_TODAY_READ,
    VENDOR_CATALOG_WRITE,
    VENDOR_RESERVATIONS_MANAGE,
    VENDOR_TEAM_MANAGE,
    VENDOR_INSIGHTS_READ,
    AGENT_CLUSTER_READ,
    AGENT_DRAFT_SYNC,
    AGENT_CLAIM_HANDOFF,
    ADMIN_EXCEPTIONS_READ,
    ADMIN_MODERATION_WRITE,
    ADMIN_AUDIT_READ,
}

object WorkspaceCapabilityGuard {
    private val agentCapabilities: Set<WorkspaceCapability> = setOf(
        WorkspaceCapability.AGENT_CLUSTER_READ,
        WorkspaceCapability.AGENT_DRAFT_SYNC,
        WorkspaceCapability.AGENT_CLAIM_HANDOFF,
    )

    private val vendorCapabilities: Set<WorkspaceCapability> = setOf(
        WorkspaceCapability.VENDOR_TODAY_READ,
        WorkspaceCapability.VENDOR_CATALOG_WRITE,
        WorkspaceCapability.VENDOR_RESERVATIONS_MANAGE,
        WorkspaceCapability.VENDOR_TEAM_MANAGE,
        WorkspaceCapability.VENDOR_INSIGHTS_READ,
    )

    private val adminCapabilities: Set<WorkspaceCapability> = setOf(
        WorkspaceCapability.ADMIN_EXCEPTIONS_READ,
        WorkspaceCapability.ADMIN_MODERATION_WRITE,
        WorkspaceCapability.ADMIN_AUDIT_READ,
    )

    fun capabilitiesFor(workspace: WorkspaceType): Set<WorkspaceCapability> = when (workspace) {
        WorkspaceType.VENDOR -> vendorCapabilities
        WorkspaceType.AGENT -> agentCapabilities
        WorkspaceType.ADMIN -> adminCapabilities
    }

    fun requireAdminReason(reason: String?): String {
        val cleaned = reason?.trim().orEmpty()
        require(cleaned.length >= 3) { "Admin actions require a non-blank audit reason (at least 3 characters)" }
        return cleaned.take(500)
    }
}
