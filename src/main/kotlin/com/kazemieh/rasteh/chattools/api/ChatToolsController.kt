package com.kazemieh.rasteh.chattools.api

import com.kazemieh.rasteh.chattools.application.ChatToolsService
import com.kazemieh.rasteh.chattools.persistence.ChatOfferCardEntity
import com.kazemieh.rasteh.chattools.persistence.MerchantQuickReplyEntity
import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.shared.security.ShopOwnershipGuard
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime

data class AddQuickReplyRequest(val shortcutKey: String, val titleFa: String, val bodyFa: String)
data class SendOfferCardRequest(
    val conversationId: Long,
    val shopLocationId: Long,
    val offerId: Long? = null,
    val titleFa: String,
    val quotedPriceMinorUnits: Long,
    val quantity: Int = 1,
    val expiresAt: OffsetDateTime,
)

@RestController
@RequestMapping("/api/v1/chat-tools")
class ChatToolsController(
    private val service: ChatToolsService,
    private val ownershipGuard: ShopOwnershipGuard,
) {
    @GetMapping("/shops/{shopLocationId}/quick-replies")
    fun listQuickReplies(@PathVariable shopLocationId: Long): List<MerchantQuickReplyEntity> =
        service.listQuickReplies(shopLocationId)

    @PostMapping("/shops/{shopLocationId}/quick-replies")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun addQuickReply(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: AddQuickReplyRequest,
    ): MerchantQuickReplyEntity {
        ownershipGuard.assertCanManageShop(principal, shopLocationId, Capability.SHOP_SUPPORT)
        return service.addQuickReply(shopLocationId, req.shortcutKey, req.titleFa, req.bodyFa)
    }

    @PostMapping("/offer-cards")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN','SUPERADMIN')")
    fun sendOfferCard(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody req: SendOfferCardRequest,
    ): ChatOfferCardEntity {
        ownershipGuard.assertCanManageShop(principal, req.shopLocationId, Capability.SHOP_SUPPORT)
        return service.sendOfferCard(req.conversationId, req.shopLocationId, req.offerId, req.titleFa, req.quotedPriceMinorUnits, req.quantity, req.expiresAt)
    }

    @PostMapping("/offer-cards/{cardId}/accept")
    fun acceptOfferCard(@PathVariable cardId: Long): ChatOfferCardEntity =
        service.acceptOfferCard(cardId)

    @GetMapping("/conversations/{conversationId}/offer-cards")
    fun listCards(@PathVariable conversationId: Long): List<ChatOfferCardEntity> =
        service.listConversationOfferCards(conversationId)
}
