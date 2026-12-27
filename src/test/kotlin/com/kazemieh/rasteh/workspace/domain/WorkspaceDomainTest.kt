package com.kazemieh.rasteh.workspace.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class WorkspaceDomainTest {
    @Test
    fun `agent workspace has least-privilege non-financial capabilities only`() {
        val caps = WorkspaceCapabilityGuard.capabilitiesFor(WorkspaceType.AGENT)
        assertThat(caps).containsExactlyInAnyOrder(
            WorkspaceCapability.AGENT_CLUSTER_READ,
            WorkspaceCapability.AGENT_DRAFT_SYNC,
            WorkspaceCapability.AGENT_CLAIM_HANDOFF,
        )
        assertThat(caps).doesNotContain(
            WorkspaceCapability.ADMIN_AUDIT_READ,
            WorkspaceCapability.VENDOR_CATALOG_WRITE,
        )
    }

    @Test
    fun `admin actions require a meaningful audit reason`() {
        assertThatThrownBy { WorkspaceCapabilityGuard.requireAdminReason("  ") }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThat(WorkspaceCapabilityGuard.requireAdminReason("  رفع خطای قیمت  "))
            .isEqualTo("رفع خطای قیمت")
    }
}
