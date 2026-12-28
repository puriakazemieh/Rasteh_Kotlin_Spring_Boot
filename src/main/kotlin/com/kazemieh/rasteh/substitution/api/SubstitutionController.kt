package com.kazemieh.rasteh.substitution.api

import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.shared.security.ShopOwnershipGuard
import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.substitution.application.SubstitutionService
import com.kazemieh.rasteh.substitution.domain.SubstitutionPolicy
import com.kazemieh.rasteh.substitution.persistence.OrderSubstitutionPreferenceEntity
import com.kazemieh.rasteh.substitution.persistence.SubstitutionProposalEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime

data class SetSubstitutionPrefRequest(val policy: SubstitutionPolicy)
data class ProposeSubstitutionRequest(
    val shopLocationId: Long,
    val originalOfferId: Long,
    val proposedOfferId: Long,
    val proposedTitleFa: String,
    val originalPriceMinorUnits: Long,
    val proposedPriceMinorUnits: Long,
    val expiresAt: OffsetDateTime,
)
data class DecideSubstitutionRequest(val approve: Boolean)

@RestController
@RequestMapping("/api/v1")
class SubstitutionController(
    private val service: SubstitutionService,
    private val ownershipGuard: ShopOwnershipGuard,
) {
    @PutMapping("/orders/{orderId}/substitution-preference")
    fun setPreference(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable orderId: Long,
        @RequestBody req: SetSubstitutionPrefRequest,
    ): OrderSubstitutionPreferenceEntity =
        service.setPreference(orderId, principal.id, req.policy)

    @PostMapping("/orders/{orderId}/substitutions")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun propose(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable orderId: Long,
        @RequestBody req: ProposeSubstitutionRequest,
    ): SubstitutionProposalEntity {
        ownershipGuard.assertCanManageOrderShop(principal, orderId, req.shopLocationId, Capability.SHOP_ORDER_OPERATE)
        return service.proposeSubstitution(
            orderId = orderId,
            shopLocationId = req.shopLocationId,
            originalOfferId = req.originalOfferId,
            proposedOfferId = req.proposedOfferId,
            proposedTitleFa = req.proposedTitleFa,
            originalPriceMinorUnits = req.originalPriceMinorUnits,
            proposedPriceMinorUnits = req.proposedPriceMinorUnits,
            expiresAt = req.expiresAt,
        )
    }

    @PostMapping("/substitutions/{proposalId}/decide")
    fun decide(
        @PathVariable proposalId: Long,
        @RequestBody req: DecideSubstitutionRequest,
    ): SubstitutionProposalEntity =
        service.decideProposal(proposalId, req.approve)

    @GetMapping("/orders/{orderId}/substitutions")
    fun listByOrder(@PathVariable orderId: Long): List<SubstitutionProposalEntity> =
        service.listByOrder(orderId)
}
