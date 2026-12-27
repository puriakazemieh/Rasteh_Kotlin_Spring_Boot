package com.kazemieh.rasteh.scorecard.api

import com.kazemieh.rasteh.scorecard.application.SellerScorecardService
import com.kazemieh.rasteh.scorecard.domain.GuaranteeClaimStatus
import com.kazemieh.rasteh.scorecard.domain.GuaranteeReferenceType
import com.kazemieh.rasteh.scorecard.domain.PublicTrustCardResponse
import com.kazemieh.rasteh.scorecard.persistence.GuaranteeClaimEntity
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*

data class OpenGuaranteeClaimRequest(
    val shopLocationId: Long,
    val referenceType: GuaranteeReferenceType,
    val referenceId: Long,
    val reason: String,
)

data class UpdateGuaranteeClaimRequest(
    val status: GuaranteeClaimStatus,
    val resolutionNote: String = "",
)

@RestController
@RequestMapping("/api/v1")
class SellerScorecardController(
    private val service: SellerScorecardService,
) {
    @GetMapping("/shops/{shopLocationId}/trust-card")
    fun getPublicTrustCard(@PathVariable shopLocationId: Long): PublicTrustCardResponse =
        service.getPublicTrustCard(shopLocationId)

    @PostMapping("/guarantee-claims")
    fun openClaim(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: OpenGuaranteeClaimRequest,
    ): GuaranteeClaimEntity =
        service.openGuaranteeClaim(
            userId = principal.id,
            shopLocationId = req.shopLocationId,
            referenceType = req.referenceType,
            referenceId = req.referenceId,
            reason = req.reason,
        )

    @GetMapping("/guarantee-claims/mine")
    fun listMyClaims(@AuthenticationPrincipal principal: UserPrincipal): List<GuaranteeClaimEntity> =
        service.listMyClaims(principal.id)

    @PatchMapping("/admin/guarantee-claims/{claimId}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERADMIN')")
    fun updateClaim(
        @PathVariable claimId: Long,
        @RequestBody req: UpdateGuaranteeClaimRequest,
    ): GuaranteeClaimEntity =
        service.updateGuaranteeClaim(claimId, req.status, req.resolutionNote)
}
