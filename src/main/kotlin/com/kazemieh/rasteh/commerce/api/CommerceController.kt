package com.kazemieh.rasteh.commerce.api

import com.kazemieh.rasteh.commerce.application.CheckoutLineRequest
import com.kazemieh.rasteh.commerce.application.CommerceService
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class PlaceOrderRequest(
    val items: List<CheckoutLineRequest>,
    val walletPaidMinorUnits: Long = 0L,
    val idempotencyKey: String,
)

data class CompletePickupRequest(val code: String)

@RestController
@RequestMapping("/api/v1/commerce")
class CommerceController(
    private val commerceService: CommerceService,
) {
    @PostMapping("/orders")
    fun placeOrder(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: PlaceOrderRequest) =
        commerceService.placeSingleShopOrder(principal.id, body.items, body.walletPaidMinorUnits, body.idempotencyKey)

    @GetMapping("/orders/{id}")
    fun getOrder(@AuthenticationPrincipal principal: UserPrincipal, @PathVariable id: UUID) =
        commerceService.getOrderForUser(principal.id, id)

    @PostMapping("/orders/{id}/pickup")
    fun completePickup(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: UUID,
        @RequestBody body: CompletePickupRequest,
    ) = commerceService.completePickup(principal.id, id, body.code)

    @PostMapping("/orders/{id}/cancel-request")
    fun requestCancel(@AuthenticationPrincipal principal: UserPrincipal, @PathVariable id: UUID) =
        commerceService.requestCancel(principal.id, id)
}

data class ApproveRefundRequest(val businessRef: String, val idempotencyKey: String)

@RestController
@RequestMapping("/api/admin/v1/commerce")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPERADMIN')")
class CommerceAdminController(
    private val commerceService: CommerceService,
) {
    @PostMapping("/reconcile")
    fun reconcile() = commerceService.runReconciliation()

    @PostMapping("/orders/{id}/refund")
    fun approveRefund(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: UUID,
        @RequestBody body: ApproveRefundRequest,
    ) = commerceService.approveCancelAndRefund(principal.id, id, body.businessRef, body.idempotencyKey)
}
