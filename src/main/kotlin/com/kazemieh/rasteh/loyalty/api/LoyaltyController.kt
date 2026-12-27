package com.kazemieh.rasteh.loyalty.api

import com.kazemieh.rasteh.loyalty.application.LoyaltyService
import com.kazemieh.rasteh.loyalty.persistence.*
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*

data class StampActionRequest(val idempotencyKey: String)
data class RegisterReferralRequest(val referrerUserId: Long, val referralCode: String)

@RestController("localLoyaltyController")
@RequestMapping("/api/v1/loyalty")
class LoyaltyController(
    private val service: LoyaltyService,
) {
    @GetMapping("/shops/{shopLocationId}/programs")
    fun listPrograms(@PathVariable shopLocationId: Long): List<ShopStampProgramEntity> =
        service.listPrograms(shopLocationId)

    @GetMapping("/cards/mine")
    fun listMyCards(@AuthenticationPrincipal principal: UserPrincipal): List<UserStampCardEntity> =
        service.listMyCards(principal.id)

    @PostMapping("/programs/{programId}/earn")
    fun earn(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable programId: Long,
        @RequestBody req: StampActionRequest,
    ): UserStampCardEntity =
        service.earnStamp(programId, principal.id, req.idempotencyKey)

    @PostMapping("/programs/{programId}/redeem")
    fun redeem(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable programId: Long,
        @RequestBody req: StampActionRequest,
    ): UserStampCardEntity =
        service.redeemReward(programId, principal.id, req.idempotencyKey)

    @PostMapping("/referrals")
    fun registerReferral(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: RegisterReferralRequest,
    ): NeighborhoodReferralEntity =
        service.registerReferral(req.referrerUserId, principal.id, req.referralCode)
}
