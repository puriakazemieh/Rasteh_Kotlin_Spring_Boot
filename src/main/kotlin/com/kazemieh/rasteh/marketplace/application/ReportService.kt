package com.kazemieh.rasteh.marketplace.application

import com.kazemieh.rasteh.marketplace.api.dto.CreateReportRequest
import com.kazemieh.rasteh.marketplace.api.dto.ReportResponse
import com.kazemieh.rasteh.marketplace.persistence.ReportRepository
import com.kazemieh.rasteh.marketplace.persistence.entity.ReportEntity
import com.kazemieh.rasteh.marketplace.api.dto.ReportDecisionResponse
import com.kazemieh.rasteh.marketplace.api.dto.ResolveReportRequest
import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.shared.error.ConflictException
import com.kazemieh.rasteh.shared.error.NotFoundException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.time.OffsetDateTime
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ReportService(
    private val reportRepository: ReportRepository,
    private val jdbc: JdbcTemplate,
) {
    private fun toResponse(r: ReportEntity) = ReportResponse(
        id = r.id, userId = r.userId, targetType = r.targetType, targetId = r.targetId,
        reason = r.reason, status = r.status, createdAt = r.createdAt,
    )

    @Transactional
    fun create(userId: Long, req: CreateReportRequest): ReportResponse =
        toResponse(
            reportRepository.save(
                ReportEntity(
                    userId = userId,
                    targetType = req.targetType.trim().uppercase(),
                    targetId = req.targetId,
                    reason = req.reason?.trim(),
                    status = "OPEN",
                )
            )
        )

    @Transactional(readOnly = true)
    fun listAll(status: String?): List<ReportResponse> =
        (if (status.isNullOrBlank()) reportRepository.findAllByOrderByIdDesc()
        else reportRepository.findAllByStatusOrderByIdDesc(status.trim().uppercase()))
            .map { toResponse(it).copy(decisionRevision = it.decisionRevision) }

    @Transactional(readOnly = true)
    fun detail(id: Long): ReportResponse = detail(
        reportRepository.findById(id).orElseThrow { notFound() },
    )

    @Transactional
    fun resolve(id: Long, actor: Long, request: ResolveReportRequest): ReportResponse {
        val status = request.status.trim().uppercase()
        val reason = request.reason?.trim()?.takeIf { it.isNotEmpty() }
        if (status !in setOf("RESOLVED", "DISMISSED") || (reason?.length ?: 0) > 2000) {
            throw BadRequestException("Invalid report decision", "INVALID_REPORT_DECISION")
        }
        val report = reportRepository.lockById(id) ?: throw notFound()
        if (request.expectedRevision != null && request.expectedRevision != report.decisionRevision) {
            val current = detail(report)
            val last = current.decisions.firstOrNull()
            if (request.expectedRevision == report.decisionRevision - 1 &&
                last?.actorUserId == actor && last.status == status && last.reason == reason
            ) return current
            throw ConflictException("Report decision changed", "REPORT_DECISION_CHANGED")
        }

        val revision = report.decisionRevision + 1
        jdbc.update(
            """insert into marketplace_report_decisions(report_id, revision, previous_status, status, actor_user_id, reason)
                values (?, ?, ?, ?, ?, ?)""",
            id, revision, report.status, status, actor, reason,
        )
        report.status = status
        report.decisionRevision = revision
        return detail(report)
    }

    private fun detail(report: ReportEntity) = toResponse(report).copy(
        decisionRevision = report.decisionRevision,
        decisions = jdbc.query(
            """select revision, previous_status, status, actor_user_id, reason, decided_at
                from marketplace_report_decisions where report_id = ? and revision <= ? order by revision desc""",
            RowMapper { row, _ ->
                ReportDecisionResponse(
                    row.getLong("revision"), row.getString("previous_status"), row.getString("status"),
                    row.getObject("actor_user_id", Long::class.javaObjectType), row.getString("reason"),
                    row.getObject("decided_at", OffsetDateTime::class.java),
                )
            }, report.id, report.decisionRevision,
        ),
    )

    private fun notFound() = NotFoundException("Report not found", "REPORT_NOT_FOUND")
}
