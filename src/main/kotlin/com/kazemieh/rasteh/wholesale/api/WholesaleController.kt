package com.kazemieh.rasteh.wholesale.api

import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.shared.security.ShopOwnershipGuard
import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.wholesale.application.WholesaleService
import com.kazemieh.rasteh.wholesale.domain.ProformaLineInput
import com.kazemieh.rasteh.wholesale.domain.WholesaleTierPoint
import com.kazemieh.rasteh.wholesale.persistence.B2bProformaInvoiceEntity
import com.kazemieh.rasteh.wholesale.persistence.WholesalePriceTierEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime

data class SaveWholesaleTiersRequest(val shopLocationId: Long, val tiers: List<WholesaleTierPoint>)
data class IssueProformaRequest(
    val shopLocationId: Long,
    val buyerBusinessName: String = "",
    val lines: List<ProformaLineInput>,
    val taxRatePercent: Int = 0,
    val validUntil: OffsetDateTime,
)

@RestController
@RequestMapping("/api/v1/wholesale")
class WholesaleController(
    private val service: WholesaleService,
    private val ownershipGuard: ShopOwnershipGuard,
) {
    @PostMapping("/offers/{offerId}/tiers")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun saveTiers(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable offerId: Long,
        @RequestBody req: SaveWholesaleTiersRequest,
    ): List<WholesalePriceTierEntity> {
        ownershipGuard.assertCanManageProductShop(principal, offerId, req.shopLocationId, Capability.SHOP_CATALOG_WRITE)
        return service.saveTiers(offerId, req.shopLocationId, req.tiers)
    }

    @GetMapping("/offers/{offerId}/tiers")
    fun listTiers(@PathVariable offerId: Long): List<WholesalePriceTierEntity> =
        service.listTiers(offerId)

    @PostMapping("/proformas")
    fun issueProforma(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: IssueProformaRequest,
    ): B2bProformaInvoiceEntity =
        service.issueProforma(req.shopLocationId, principal.id, req.buyerBusinessName, req.lines, req.taxRatePercent, req.validUntil)

    @PostMapping("/proformas/{proformaId}/accept")
    fun acceptProforma(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable proformaId: Long,
    ): B2bProformaInvoiceEntity =
        service.acceptProforma(proformaId, principal.id)

    @GetMapping("/proformas/mine")
    fun listMine(@AuthenticationPrincipal principal: UserPrincipal): List<B2bProformaInvoiceEntity> =
        service.listMyProformas(principal.id)
}
