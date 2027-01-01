package com.kazemieh.rasteh.marketplace.api

import com.kazemieh.rasteh.marketplace.api.dto.ResolveReportRequest
import com.kazemieh.rasteh.marketplace.application.ReportService
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

/** رسیدگی به گزارش‌ها (ادمین). */
@RestController
@RequestMapping("/api/admin/reports")
@PreAuthorize("hasAnyRole('ADMIN','SUPERADMIN')")
class AdminReportController(private val service: ReportService) {
    @GetMapping
    fun list(@RequestParam(required = false) status: String?) = service.listAll(status)

    @GetMapping("/{id}")
    fun detail(@PathVariable id: Long) = service.detail(id)

    @PostMapping("/{id}/resolve")
    fun resolve(@PathVariable id: Long, @AuthenticationPrincipal actor: UserPrincipal,
        @RequestBody req: ResolveReportRequest,
    ) = service.resolve(id, actor.id, req)
}
