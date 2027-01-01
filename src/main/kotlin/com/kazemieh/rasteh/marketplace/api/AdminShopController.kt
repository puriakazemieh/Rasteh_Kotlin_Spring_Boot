package com.kazemieh.rasteh.marketplace.api

import com.kazemieh.rasteh.marketplace.application.AdminShopService
import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.api.dto.ReviewShopRequest
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/admin/shops")
@PreAuthorize("hasAnyRole('ADMIN','SUPERADMIN')")
class AdminShopController(
    private val adminShopService: AdminShopService,
) {
    /** صفِ تأیید (پیش‌فرض PENDING) — adminDash. */
    @GetMapping
    fun list(@RequestParam(required = false, defaultValue = "PENDING") status: ShopStatus) =
        adminShopService.listByStatus(status)

    @PostMapping("/{id}/approve")
    fun approve(@PathVariable id: Long, @AuthenticationPrincipal actor: UserPrincipal,
        @RequestBody(required = false) request: ReviewShopRequest?,
    ) = adminShopService.review(id, actor.id, ShopStatus.APPROVED, request ?: ReviewShopRequest())

    @PostMapping("/{id}/reject")
    fun reject(@PathVariable id: Long, @AuthenticationPrincipal actor: UserPrincipal,
        @RequestBody(required = false) request: ReviewShopRequest?,
    ) = adminShopService.review(id, actor.id, ShopStatus.REJECTED, request ?: ReviewShopRequest())

    @PostMapping("/{id}/suspend")
    fun suspend(@PathVariable id: Long, @AuthenticationPrincipal actor: UserPrincipal,
        @RequestBody(required = false) request: ReviewShopRequest?,
    ) = adminShopService.review(id, actor.id, ShopStatus.SUSPENDED, request ?: ReviewShopRequest())
}
