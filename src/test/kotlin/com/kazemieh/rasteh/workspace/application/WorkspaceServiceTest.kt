package com.kazemieh.rasteh.workspace.application

import com.kazemieh.rasteh.workspace.persistence.AgentOfflineDraftEntity
import com.kazemieh.rasteh.workspace.persistence.AgentOfflineDraftRepository
import com.kazemieh.rasteh.workspace.persistence.WorkspaceAuditEventEntity
import com.kazemieh.rasteh.workspace.persistence.WorkspaceAuditEventRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import java.util.UUID

class WorkspaceServiceTest {
    private val jdbc = mockk<NamedParameterJdbcTemplate>()
    private val auditRepository = mockk<WorkspaceAuditEventRepository>()
    private val agentDraftRepository = mockk<AgentOfflineDraftRepository>()

    private val service = WorkspaceService(
        jdbc = jdbc,
        auditRepository = auditRepository,
        agentDraftRepository = agentDraftRepository,
    )

    @Test
    fun `vendor today rejects access to a shop not owned by the actor`() {
        val shopId = UUID.randomUUID()
        every { jdbc.queryForObject(any<String>(), any<MapSqlParameterSource>(), Long::class.java) } returns 0L

        assertThatThrownBy { service.getVendorToday(actorUserId = 10L, shopLocationId = shopId) }
            .isInstanceOf(SecurityException::class.java)
    }

    @Test
    fun `vendor today returns SQL-counted projection for owned shop`() {
        val shopId = UUID.randomUUID()
        every { jdbc.queryForObject(any<String>(), any<MapSqlParameterSource>(), Long::class.java) } returnsMany listOf(1L, 12L, 3L, 2L)

        val projection = service.getVendorToday(actorUserId = 10L, shopLocationId = shopId)
        assertThat(projection.activeOffersCount).isEqualTo(12L)
        assertThat(projection.staleOffersCount).isEqualTo(3L)
        assertThat(projection.pendingReservationsCount).isEqualTo(2L)
    }

    @Test
    fun `agent draft sync is idempotent and returns existing draft`() {
        val existing = AgentOfflineDraftEntity(agentUserId = 5L, clientIdempotencyKey = "draft-1", shopName = "الکتریکی نور")
        every { agentDraftRepository.findByClientIdempotencyKey("draft-1") } returns existing

        val result = service.syncAgentDraft(5L, null, "draft-1", "الکتریکی نور")
        assertThat(result).isSameAs(existing)
        verify(exactly = 0) { agentDraftRepository.save(any()) }
    }

    @Test
    fun `admin audit action rejects blank reason and persists valid reason`() {
        assertThatThrownBy { service.recordAdminAction(1L, "SUSPEND_SHOP", "  ") }
            .isInstanceOf(IllegalArgumentException::class.java)

        every { auditRepository.save(any<WorkspaceAuditEventEntity>()) } answers { firstArg() }
        val saved = service.recordAdminAction(1L, "SUSPEND_SHOP", "گزارش تکراری قیمت اشتباه")
        assertThat(saved.action).isEqualTo("SUSPEND_SHOP")
        assertThat(saved.reason).isEqualTo("گزارش تکراری قیمت اشتباه")
    }
}
