package com.kazemieh.rasteh.safety.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "chat_user_blocks")
class ChatUserBlockEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "blocker_user_id", nullable = false)
    var blockerUserId: Long = 0,

    @Column(name = "blocked_user_id", nullable = false)
    var blockedUserId: Long = 0,

    @Column(name = "reason", nullable = false, length = 255)
    var reason: String = "",

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "chat_safety_flags")
class ChatSafetyFlagEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "conversation_id", nullable = false)
    var conversationId: Long = 0,

    @Column(name = "message_id")
    var messageId: Long? = null,

    @Column(name = "sender_user_id", nullable = false)
    var senderUserId: Long = 0,

    @Column(name = "rule_code", nullable = false, length = 64)
    var ruleCode: String = "",

    @Column(name = "severity", nullable = false, length = 16)
    var severity: String = "",

    @Column(name = "warning_banner_fa", nullable = false, length = 512)
    var warningBannerFa: String = "",

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "shop_contact_privacy")
class ShopContactPrivacyEntity(
    @Id
    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "reveal_phone_enabled", nullable = false)
    var revealPhoneEnabled: Boolean = true,

    @Column(name = "hide_outside_business_hours", nullable = false)
    var hideOutsideBusinessHours: Boolean = false,

    @Column(name = "business_start_hour", nullable = false)
    var businessStartHour: Int = 9,

    @Column(name = "business_end_hour", nullable = false)
    var businessEndHour: Int = 21,

    @Column(name = "max_reveals_per_hour", nullable = false)
    var maxRevealsPerHour: Int = 10,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "safe_deal_intents")
class SafeDealIntentEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "buyer_user_id", nullable = false)
    var buyerUserId: Long = 0,

    @Column(name = "seller_user_id", nullable = false)
    var sellerUserId: Long = 0,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "offer_id")
    var offerId: Long? = null,

    @Column(name = "amount_minor_units", nullable = false)
    var amountMinorUnits: Long = 0,

    @Column(name = "currency", nullable = false, length = 8)
    var currency: String = "IRR",

    @Column(name = "status", nullable = false, length = 32)
    var status: String = "OFFERED",

    @Column(name = "partner_code", nullable = false, length = 64)
    var partnerCode: String = "UNCONFIGURED",

    @Column(name = "partner_ref", length = 128)
    var partnerRef: String? = null,

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    var idempotencyKey: String = "",

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now(),
)

interface ChatUserBlockRepository : JpaRepository<ChatUserBlockEntity, Long> {
    fun existsByBlockerUserIdAndBlockedUserId(blockerUserId: Long, blockedUserId: Long): Boolean
    fun findAllByBlockerUserIdOrderByCreatedAtDesc(blockerUserId: Long): List<ChatUserBlockEntity>
    fun deleteByBlockerUserIdAndBlockedUserId(blockerUserId: Long, blockedUserId: Long): Long
}

interface ChatSafetyFlagRepository : JpaRepository<ChatSafetyFlagEntity, Long> {
    fun findAllByConversationIdOrderByCreatedAtDesc(conversationId: Long): List<ChatSafetyFlagEntity>
    fun countBySenderUserIdAndCreatedAtAfter(senderUserId: Long, after: OffsetDateTime): Long
}

interface ShopContactPrivacyRepository : JpaRepository<ShopContactPrivacyEntity, Long>

interface SafeDealIntentRepository : JpaRepository<SafeDealIntentEntity, Long> {
    fun findByIdempotencyKey(idempotencyKey: String): SafeDealIntentEntity?
    fun findAllByBuyerUserIdOrSellerUserIdOrderByCreatedAtDesc(
        buyerUserId: Long,
        sellerUserId: Long,
    ): List<SafeDealIntentEntity>
}
