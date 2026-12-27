package com.kazemieh.rasteh.ecosystem.api

import com.kazemieh.rasteh.ecosystem.application.EcosystemPromotionService
import com.kazemieh.rasteh.ecosystem.domain.PlacementType
import com.kazemieh.rasteh.ecosystem.persistence.LocalFlashDealEntity
import com.kazemieh.rasteh.ecosystem.persistence.PartnerInstallationEntity
import com.kazemieh.rasteh.ecosystem.persistence.SponsoredPlacementEntity
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime

data class CreateSponsoredPlacementRequest(
    val offerId: Long,
    val shopVerified: Boolean,
    val offerStale: Boolean,
    val offerActive: Boolean = true,
    val placementType: PlacementType = PlacementType.LADDER,
    val startsAt: OffsetDateTime,
    val endsAt: OffsetDateTime,
)

data class CreateLocalFlashDealRequest(
    val offerId: Long,
    val shopVerified: Boolean,
    val offerStale: Boolean,
    val offerActive: Boolean = true,
    val claimedBasePriceMinorUnits: Long,
    val dealPriceMinorUnits: Long,
    val historicalPricesMinorUnits: List<Long>,
    val startsAt: OffsetDateTime,
    val endsAt: OffsetDateTime,
)

data class InstallPartnerPluginRequest(
    val partnerId: Long,
    val requestedScopes: List<String>,
)

@RestController
@RequestMapping("/api/v1")
class EcosystemPromotionController(
    private val service: EcosystemPromotionService,
) {
    @GetMapping("/flash-deals/today")
    fun listTodayFlashDeals(): List<LocalFlashDealEntity> =
        service.listTodayFlashDeals()

    @PostMapping("/shops/{shopLocationId}/sponsored-placements")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun createPlacement(
        @PathVariable shopLocationId: Long,
        @RequestBody req: CreateSponsoredPlacementRequest,
    ): SponsoredPlacementEntity =
        service.createSponsoredPlacement(
            shopLocationId = shopLocationId,
            offerId = req.offerId,
            shopVerified = req.shopVerified,
            offerStale = req.offerStale,
            offerActive = req.offerActive,
            placementType = req.placementType,
            startsAt = req.startsAt,
            endsAt = req.endsAt,
        )

    @GetMapping("/shops/{shopLocationId}/sponsored-placements")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun listPlacements(@PathVariable shopLocationId: Long): List<SponsoredPlacementEntity> =
        service.listShopPlacements(shopLocationId)

    @PostMapping("/shops/{shopLocationId}/flash-deals")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun createFlashDeal(
        @PathVariable shopLocationId: Long,
        @RequestBody req: CreateLocalFlashDealRequest,
    ): LocalFlashDealEntity =
        service.createLocalFlashDeal(
            shopLocationId = shopLocationId,
            offerId = req.offerId,
            shopVerified = req.shopVerified,
            offerStale = req.offerStale,
            offerActive = req.offerActive,
            claimedBasePriceMinorUnits = req.claimedBasePriceMinorUnits,
            dealPriceMinorUnits = req.dealPriceMinorUnits,
            historicalPricesMinorUnits = req.historicalPricesMinorUnits,
            startsAt = req.startsAt,
            endsAt = req.endsAt,
        )

    @PostMapping("/shops/{shopLocationId}/plugins/install")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun installPlugin(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: InstallPartnerPluginRequest,
    ): PartnerInstallationEntity =
        service.installPartner(
            partnerId = req.partnerId,
            shopLocationId = shopLocationId,
            requestedScopes = req.requestedScopes,
            consentedByUserId = principal.id,
        )

    @DeleteMapping("/shops/{shopLocationId}/plugins/{installationId}")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun revokePlugin(
        @PathVariable shopLocationId: Long,
        @PathVariable installationId: Long,
    ): PartnerInstallationEntity =
        service.revokeInstallation(installationId)

    @GetMapping("/shops/{shopLocationId}/plugins")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun listPlugins(@PathVariable shopLocationId: Long): List<PartnerInstallationEntity> =
        service.listActiveInstallations(shopLocationId)
}
