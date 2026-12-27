package com.kazemieh.rasteh.workspace.api

import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.workspace.application.AdminExceptionQueueProjection
import com.kazemieh.rasteh.workspace.application.AgentWorkspaceSummary
import com.kazemieh.rasteh.workspace.application.VendorShopSummary
import com.kazemieh.rasteh.workspace.application.VendorTodayProjection
import com.kazemieh.rasteh.workspace.application.WorkspaceAuditPage
import com.kazemieh.rasteh.workspace.application.WorkspaceService
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class SyncAgentDraftRequest(
    val clusterId: UUID? = null,
    val clientIdempotencyKey: String,
    val shopName: String,
    val payloadJson: String = "{}",
)

data class AdminAuditActionRequest(
    val action: String,
    val reason: String,
    val shopLocationId: UUID? = null,
)

@RestController
@RequestMapping("/api/v1/workspaces")
class WorkspaceController(
    private val workspaceService: WorkspaceService,
) {
    @GetMapping("/vendor/shops")
    fun vendorShops(@AuthenticationPrincipal principal: UserPrincipal): List<VendorShopSummary> =
        workspaceService.listVendorShops(principal.id)

    @GetMapping("/vendor/{shopLocationId}/today")
    fun vendorToday(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: UUID,
    ): VendorTodayProjection = workspaceService.getVendorToday(principal.id, shopLocationId)

    @GetMapping("/agent/summary")
    fun agentSummary(@AuthenticationPrincipal principal: UserPrincipal): AgentWorkspaceSummary =
        workspaceService.getAgentSummary(principal.id)

    @PostMapping("/agent/drafts/sync")
    fun syncAgentDraft(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody body: SyncAgentDraftRequest,
    ) = workspaceService.syncAgentDraft(
        agentUserId = principal.id,
        clusterId = body.clusterId,
        clientIdempotencyKey = body.clientIdempotencyKey,
        shopName = body.shopName,
        payloadJson = body.payloadJson,
    )
}

@RestController
@RequestMapping("/api/admin/v1/workspaces")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPERADMIN')")
class AdminWorkspaceController(
    private val workspaceService: WorkspaceService,
) {
    @GetMapping("/exceptions")
    fun exceptions(): AdminExceptionQueueProjection = workspaceService.getAdminExceptionQueue()

    @GetMapping("/audit")
    fun audit(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): WorkspaceAuditPage = workspaceService.listAuditEvents(page, size)

    @PostMapping("/audit")
    fun recordAction(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody body: AdminAuditActionRequest,
    ) = workspaceService.recordAdminAction(principal.id, body.action, body.reason, body.shopLocationId)
}
