package com.kazemieh.rasteh.safety.api

import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.safety.application.ChatSafetyService
import com.kazemieh.rasteh.safety.application.PhoneRevealDecision
import com.kazemieh.rasteh.safety.domain.ChatSafetyScanResult
import com.kazemieh.rasteh.safety.domain.SafeDealStatus
import com.kazemieh.rasteh.safety.persistence.ChatUserBlockEntity
import com.kazemieh.rasteh.safety.persistence.SafeDealIntentEntity
import com.kazemieh.rasteh.safety.persistence.ShopContactPrivacyEntity
import com.kazemieh.rasteh.shared.security.ShopOwnershipGuard
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*

data class ScanChatMessageRequest(
    val conversationId: Long,
    val messageId: Long? = null,
    val body: String,
)

data class BlockChatUserRequest(
    val blockedUserId: Long,
    val reason: String = "",
)

data class UpdateContactPrivacyRequest(
    val revealPhoneEnabled: Boolean = true,
    val hideOutsideBusinessHours: Boolean = false,
    val businessStartHour: Int = 9,
    val businessEndHour: Int = 21,
    val maxRevealsPerHour: Int = 10,
)

data class CreateSafeDealRequest(
    val sellerUserId: Long,
    val shopLocationId: Long,
    val offerId: Long? = null,
    val amountMinorUnits: Long,
    val idempotencyKey: String,
)

data class TransitionSafeDealRequest(
    val targetStatus: SafeDealStatus,
    val idempotencyKey: String,
)

@RestController
@RequestMapping("/api/v1")
class ChatSafetyController(
    private val service: ChatSafetyService,
    private val ownershipGuard: ShopOwnershipGuard,
) {
    @PostMapping("/chat/safety/scan")
    fun scanMessage(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: ScanChatMessageRequest,
    ): ChatSafetyScanResult =
        service.scanAndRecordMessage(
            conversationId = req.conversationId,
            messageId = req.messageId,
            senderUserId = principal.id,
            body = req.body,
        )

    @PostMapping("/chat/blocks")
    fun blockUser(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: BlockChatUserRequest,
    ): ChatUserBlockEntity =
        service.blockUser(principal.id, req.blockedUserId, req.reason)

    @DeleteMapping("/chat/blocks/{blockedUserId}")
    fun unblockUser(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable blockedUserId: Long,
    ) {
        service.unblockUser(principal.id, blockedUserId)
    }

    @GetMapping("/chat/blocks")
    fun listBlocks(@AuthenticationPrincipal principal: UserPrincipal): List<ChatUserBlockEntity> =
        service.listBlockedUsers(principal.id)

    @PutMapping("/shops/{shopLocationId}/contact-privacy")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun updateContactPrivacy(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: UpdateContactPrivacyRequest,
    ): ShopContactPrivacyEntity {
        ownershipGuard.assertCanManageShop(principal, shopLocationId, Capability.SHOP_SUPPORT)
        return service.updateContactPrivacy(
            shopLocationId = shopLocationId,
            revealPhoneEnabled = req.revealPhoneEnabled,
            hideOutsideBusinessHours = req.hideOutsideBusinessHours,
            businessStartHour = req.businessStartHour,
            businessEndHour = req.businessEndHour,
            maxRevealsPerHour = req.maxRevealsPerHour,
        )
    }

    @PostMapping("/shops/{shopLocationId}/phone-reveal")
    fun requestPhoneReveal(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestParam(defaultValue = "") phone: String,
    ): PhoneRevealDecision =
        service.requestPhoneReveal(principal.id, shopLocationId, phone)

    @PostMapping("/safe-deals")
    fun createSafeDeal(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: CreateSafeDealRequest,
    ): SafeDealIntentEntity =
        service.createSafeDealIntent(
            buyerUserId = principal.id,
            sellerUserId = req.sellerUserId,
            shopLocationId = req.shopLocationId,
            offerId = req.offerId,
            amountMinorUnits = req.amountMinorUnits,
            idempotencyKey = req.idempotencyKey,
        )

    @PostMapping("/safe-deals/{id}/transition")
    fun transitionSafeDeal(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: Long,
        @RequestBody req: TransitionSafeDealRequest,
    ): SafeDealIntentEntity =
        service.transitionSafeDeal(id, principal.id, req.targetStatus, req.idempotencyKey)

    @GetMapping("/safe-deals/mine")
    fun listMySafeDeals(@AuthenticationPrincipal principal: UserPrincipal): List<SafeDealIntentEntity> =
        service.listMySafeDeals(principal.id)
}
