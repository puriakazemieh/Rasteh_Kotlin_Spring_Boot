package com.kazemieh.rasteh.wallet.api.controller

import com.kazemieh.rasteh.wallet.api.dto.*
import com.kazemieh.rasteh.wallet.application.AdminWalletService
import com.kazemieh.rasteh.wallet.persistence.entity.WithdrawalStatus
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/admin/wallet")
@Tag(name = "Admin Wallet")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPERADMIN')")
class AdminWalletController(
    private val adminWalletService: AdminWalletService
) {

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/adjust")
    fun adjustBalance(@RequestBody req: AdminAdjustBalanceRequest) {
        adminWalletService.adjustBalance(req)
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/users/search")
    fun searchUsers(@RequestParam query: String): List<UserWalletInfoResponse> =
        adminWalletService.searchUsersWithWallet(query)

    @GetMapping("/withdrawals")
    fun listWithdrawals(@RequestParam(required = false) status: WithdrawalStatus?): List<WithdrawalRequestResponse> =
        adminWalletService.listWithdrawalRequests(status)

    @PostMapping("/withdrawals/{id}/process")
    fun processWithdrawal(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: Long,
        @RequestBody req: AdminProcessWithdrawalRequest) = adminWalletService.processWithdrawal(id, req, user.id)

    @PostMapping("/withdrawals/{id}/ownership")
    fun refreshOwnership(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: Long) =
        adminWalletService.refreshPayoutOwnership(id, user.id)

    @PostMapping("/withdrawals/{id}/cases")
    fun openCase(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: Long, @RequestBody req: OpenPayoutCase) =
        adminWalletService.openPayoutCase(id, user.id, req)

    @PostMapping("/withdrawals/{id}/cases/{caseId}/close")
    fun closeCase(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: Long, @PathVariable caseId: Long,
        @RequestBody req: ClosePayoutCase) = adminWalletService.closePayoutCase(id, user.id, caseId, req)
}
