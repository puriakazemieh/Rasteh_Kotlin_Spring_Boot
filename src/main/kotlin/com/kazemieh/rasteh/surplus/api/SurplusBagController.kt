package com.kazemieh.rasteh.surplus.api

import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.shared.security.ShopOwnershipGuard
import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.surplus.application.SurplusBagService
import com.kazemieh.rasteh.surplus.domain.SurplusConditionType
import com.kazemieh.rasteh.surplus.persistence.SurplusBagReservationEntity
import com.kazemieh.rasteh.surplus.persistence.SurplusLocalBagEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime

data class PublishSurplusBagRequest(
    val shopLocationId: Long,
    val titleFa: String,
    val conditionType: SurplusConditionType,
    val conditionDisclosureFa: String = "",
    val originalValueMinorUnits: Long,
    val bagPriceMinorUnits: Long,
    val quantityTotal: Int,
    val pickupWindowStart: OffsetDateTime,
    val pickupWindowEnd: OffsetDateTime,
)

data class ReserveSurplusBagRequest(val quantity: Int = 1)

@RestController
@RequestMapping("/api/v1/surplus-bags")
class SurplusBagController(
    private val service: SurplusBagService,
    private val ownershipGuard: ShopOwnershipGuard,
) {
    @GetMapping("/today")
    fun listToday(): List<SurplusLocalBagEntity> = service.listAvailableToday()

    @PostMapping
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun publish(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: PublishSurplusBagRequest,
    ): SurplusLocalBagEntity {
        ownershipGuard.assertCanManageShop(principal, req.shopLocationId, Capability.SHOP_CATALOG_WRITE)
        return service.publishBag(
            req.shopLocationId, req.titleFa, req.conditionType, req.conditionDisclosureFa,
            req.originalValueMinorUnits, req.bagPriceMinorUnits, req.quantityTotal,
            req.pickupWindowStart, req.pickupWindowEnd,
        )
    }

    @PostMapping("/{bagId}/reserve")
    fun reserve(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable bagId: Long,
        @RequestBody req: ReserveSurplusBagRequest,
    ): SurplusBagReservationEntity =
        service.reserveBag(bagId, principal.id, req.quantity)
}
