package com.kazemieh.rasteh.chattools.application

import com.kazemieh.rasteh.chattools.persistence.*
import com.kazemieh.rasteh.safety.domain.ChatSafetyScanner
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

@Service
class ChatToolsService(
    private val quickReplyRepository: MerchantQuickReplyRepository,
    private val automationRepository: MerchantChatAutomationRepository,
    private val offerCardRepository: ChatOfferCardRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional(readOnly = true)
    fun listQuickReplies(shopLocationId: Long): List<MerchantQuickReplyEntity> =
        quickReplyRepository.findAllByShopLocationIdOrderByIdAsc(shopLocationId)

    @Transactional
    fun addQuickReply(shopLocationId: Long, shortcutKey: String, titleFa: String, bodyFa: String): MerchantQuickReplyEntity {
        require(shortcutKey.isNotBlank() && titleFa.isNotBlank() && bodyFa.isNotBlank()) { "All quick reply fields required" }
        val scan = ChatSafetyScanner.scan(bodyFa)
        require(!scan.flagged) { "Quick reply blocked by safety scanner: ${scan.primaryWarningBannerFa}" }
        return quickReplyRepository.save(
            MerchantQuickReplyEntity(
                shopLocationId = shopLocationId,
                shortcutKey = shortcutKey.trim(),
                titleFa = titleFa.trim(),
                bodyFa = bodyFa.trim(),
                updatedAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional(readOnly = true)
    fun evaluateAwayAutoReply(shopLocationId: Long, isShopOpenNow: Boolean): String? {
        if (isShopOpenNow) return null
        val auto = automationRepository.findById(shopLocationId).orElse(null) ?: return null
        return if (auto.awayReplyEnabled && auto.awayMessageFa.isNotBlank()) auto.awayMessageFa else null
    }

    @Transactional
    fun sendOfferCard(
        conversationId: Long,
        shopLocationId: Long,
        offerId: Long?,
        titleFa: String,
        quotedPriceMinorUnits: Long,
        quantity: Int,
        expiresAt: OffsetDateTime,
    ): ChatOfferCardEntity {
        val now = OffsetDateTime.now(clock)
        require(titleFa.isNotBlank()) { "Offer card title required" }
        require(quotedPriceMinorUnits > 0L) { "quotedPriceMinorUnits must be positive IRR" }
        require(quantity > 0) { "quantity must be positive" }
        require(expiresAt.isAfter(now)) { "expiresAt must be in the future" }
        val scan = ChatSafetyScanner.scan(titleFa)
        require(!scan.flagged) { "Offer card title blocked by safety scanner" }

        return offerCardRepository.save(
            ChatOfferCardEntity(
                conversationId = conversationId,
                shopLocationId = shopLocationId,
                offerId = offerId,
                titleFa = titleFa.trim(),
                quotedPriceMinorUnits = quotedPriceMinorUnits,
                quantity = quantity,
                expiresAt = expiresAt,
                status = "SENT",
                createdAt = now,
            ),
        )
    }

    @Transactional
    fun acceptOfferCard(cardId: Long): ChatOfferCardEntity {
        val card = offerCardRepository.findById(cardId).orElseThrow { NoSuchElementException("Offer card $cardId not found") }
        require(card.status == "SENT") { "Offer card status is ${card.status}" }
        val now = OffsetDateTime.now(clock)
        if (!card.expiresAt.isAfter(now)) {
            card.status = "EXPIRED"
            offerCardRepository.save(card)
            throw IllegalStateException("Offer card has expired")
        }
        card.status = "ACCEPTED"
        return offerCardRepository.save(card)
    }

    @Transactional(readOnly = true)
    fun listConversationOfferCards(conversationId: Long): List<ChatOfferCardEntity> =
        offerCardRepository.findAllByConversationIdOrderByCreatedAtDesc(conversationId)
}
