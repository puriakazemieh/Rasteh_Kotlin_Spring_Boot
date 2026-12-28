package com.kazemieh.rasteh.chattools.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "merchant_quick_replies")
class MerchantQuickReplyEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "shortcut_key", nullable = false, length = 48) var shortcutKey: String = "",
    @Column(name = "title_fa", nullable = false, length = 120) var titleFa: String = "",
    @Column(name = "body_fa", nullable = false, columnDefinition = "TEXT") var bodyFa: String = "",
    @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "merchant_chat_automation")
class MerchantChatAutomationEntity(
    @Id @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "away_reply_enabled", nullable = false) var awayReplyEnabled: Boolean = false,
    @Column(name = "away_message_fa", nullable = false, columnDefinition = "TEXT") var awayMessageFa: String = "",
    @Column(name = "greeting_message_fa", nullable = false, columnDefinition = "TEXT") var greetingMessageFa: String = "",
    @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "chat_offer_cards")
class ChatOfferCardEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "conversation_id", nullable = false) var conversationId: Long = 0,
    @Column(name = "shop_location_id", nullable = false) var shopLocationId: Long = 0,
    @Column(name = "offer_id") var offerId: Long? = null,
    @Column(name = "title_fa", nullable = false, length = 200) var titleFa: String = "",
    @Column(name = "quoted_price_minor_units", nullable = false) var quotedPriceMinorUnits: Long = 0,
    @Column(name = "quantity", nullable = false) var quantity: Int = 1,
    @Column(name = "expires_at", nullable = false) var expiresAt: OffsetDateTime = OffsetDateTime.now(),
    @Column(name = "status", nullable = false, length = 24) var status: String = "SENT",
    @Column(name = "created_at", nullable = false) var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

interface MerchantQuickReplyRepository : JpaRepository<MerchantQuickReplyEntity, Long> {
    fun findAllByShopLocationIdOrderByIdAsc(shopLocationId: Long): List<MerchantQuickReplyEntity>
}

interface MerchantChatAutomationRepository : JpaRepository<MerchantChatAutomationEntity, Long>

interface ChatOfferCardRepository : JpaRepository<ChatOfferCardEntity, Long> {
    fun findAllByConversationIdOrderByCreatedAtDesc(conversationId: Long): List<ChatOfferCardEntity>
    fun findAllByStatusAndExpiresAtBefore(status: String, now: OffsetDateTime): List<ChatOfferCardEntity>
}
