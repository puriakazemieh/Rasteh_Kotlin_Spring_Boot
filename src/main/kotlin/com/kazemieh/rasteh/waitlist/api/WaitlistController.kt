package com.kazemieh.rasteh.waitlist.api

import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.waitlist.application.WaitlistService
import com.kazemieh.rasteh.waitlist.persistence.ShopCheckInOfferEntity
import com.kazemieh.rasteh.waitlist.persistence.ShopCheckInRedemptionEntity
import com.kazemieh.rasteh.waitlist.persistence.ShopWaitlistTicketEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*

data class JoinWaitlistRequest(val partyNote: String = "")
data class RedeemCheckInRequest(val qrSecret: String)

data class PublicCheckInOfferDto(
    val id: Long,
    val shopLocationId: Long,
    val titleFa: String,
    val rewardDescriptionFa: String,
    val maxRedemptionsPerUser: Int,
    val expiresAt: String?,
)

@RestController
@RequestMapping("/api/v1")
class WaitlistController(
    private val service: WaitlistService,
) {
    @PostMapping("/shops/{shopLocationId}/waitlist")
    fun join(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: JoinWaitlistRequest,
    ): ShopWaitlistTicketEntity =
        service.joinWaitlist(shopLocationId, principal.id, req.partyNote)

    @GetMapping("/waitlist/mine")
    fun listMine(@AuthenticationPrincipal principal: UserPrincipal): List<ShopWaitlistTicketEntity> =
        service.listMyTickets(principal.id)

    @GetMapping("/shops/{shopLocationId}/checkin-offers")
    fun listOffers(@PathVariable shopLocationId: Long): List<PublicCheckInOfferDto> =
        service.listActiveCheckInOffers(shopLocationId).map {
            PublicCheckInOfferDto(
                id = it.id ?: 0L,
                shopLocationId = it.shopLocationId,
                titleFa = it.titleFa,
                rewardDescriptionFa = it.rewardDescriptionFa,
                maxRedemptionsPerUser = it.maxRedemptionsPerUser,
                expiresAt = it.expiresAt?.toString(),
            )
        }

    @PostMapping("/checkin-offers/{offerId}/redeem")
    fun redeem(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable offerId: Long,
        @RequestBody req: RedeemCheckInRequest,
    ): ShopCheckInRedemptionEntity =
        service.redeemCheckInOffer(offerId, principal.id, req.qrSecret)
}
