package com.kazemieh.rasteh.safety.application

import com.kazemieh.rasteh.platform.application.PlatformService
import com.kazemieh.rasteh.platform.domain.ModerationQueueType
import com.kazemieh.rasteh.platform.domain.ModerationSeverity
import com.kazemieh.rasteh.safety.domain.*
import com.kazemieh.rasteh.safety.persistence.*
import com.kazemieh.rasteh.shared.error.ChatAccessDeniedException
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap

@Configuration
class EscrowPartnerConfig {
    @Bean
    fun escrowPartnerAdapter(): EscrowPartnerAdapter = FailClosedEscrowPartnerAdapter()
}

data class PhoneRevealDecision(
    val allowed: Boolean,
    val maskedOrPhone: String?,
    val reasonFa: String?,
)

@Service
class ChatSafetyService(
    private val blockRepository: ChatUserBlockRepository,
    private val flagRepository: ChatSafetyFlagRepository,
    private val contactPrivacyRepository: ShopContactPrivacyRepository,
    private val safeDealRepository: SafeDealIntentRepository,
    private val escrowPartnerAdapter: EscrowPartnerAdapter,
    @Value("\${app.escrow.partner-enabled:false}")
    private val partnerEscrowEnabled: Boolean = false,
    private val clock: Clock = Clock.systemUTC(),
    private val platformService: PlatformService? = null,
) {
    private val revealWindows = ConcurrentHashMap<String, ArrayDeque<Instant>>()

    @Transactional
    fun blockUser(blockerUserId: Long, blockedUserId: Long, reason: String = ""): ChatUserBlockEntity {
        require(blockerUserId != blockedUserId) { "Cannot block yourself" }
        if (blockRepository.existsByBlockerUserIdAndBlockedUserId(blockerUserId, blockedUserId)) {
            return blockRepository.findAllByBlockerUserIdOrderByCreatedAtDesc(blockerUserId)
                .first { it.blockedUserId == blockedUserId }
        }
        return blockRepository.save(
            ChatUserBlockEntity(
                blockerUserId = blockerUserId,
                blockedUserId = blockedUserId,
                reason = reason.trim().take(255),
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional
    fun unblockUser(blockerUserId: Long, blockedUserId: Long) {
        blockRepository.deleteByBlockerUserIdAndBlockedUserId(blockerUserId, blockedUserId)
    }

    @Transactional(readOnly = true)
    fun listBlockedUsers(blockerUserId: Long): List<ChatUserBlockEntity> =
        blockRepository.findAllByBlockerUserIdOrderByCreatedAtDesc(blockerUserId)

    @Transactional(readOnly = true)
    fun assertNotBlocked(userA: Long, userB: Long) {
        val aBlockedB = blockRepository.existsByBlockerUserIdAndBlockedUserId(userA, userB)
        val bBlockedA = blockRepository.existsByBlockerUserIdAndBlockedUserId(userB, userA)
        if (aBlockedB || bBlockedA) {
            throw ChatAccessDeniedException(userB)
        }
    }

    @Transactional
    fun scanAndRecordMessage(
        conversationId: Long,
        messageId: Long?,
        senderUserId: Long,
        body: String,
    ): ChatSafetyScanResult {
        val result = ChatSafetyScanner.scan(body)
        if (result.flagged) {
            val now = OffsetDateTime.now(clock)
            result.findings.forEach { finding ->
                flagRepository.save(
                    ChatSafetyFlagEntity(
                        conversationId = conversationId,
                        messageId = messageId,
                        senderUserId = senderUserId,
                        ruleCode = finding.ruleCode.name,
                        severity = finding.severity.name,
                        warningBannerFa = finding.warningBannerFa,
                        createdAt = now,
                    ),
                )
                if (finding.severity == SafetySeverity.HIGH) {
                    platformService?.let { ps ->
                        runCatching {
                            ps.openModerationCase(
                                queueType = ModerationQueueType.CHAT,
                                targetId = "chat-conv:$conversationId:msg:${messageId ?: 0}",
                                severity = ModerationSeverity.HIGH,
                                auditNote = "Chat safety rule ${finding.ruleCode.name} triggered by user $senderUserId",
                            )
                        }
                    }
                }
            }
        }
        return result
    }

    @Transactional
    fun updateContactPrivacy(
        shopLocationId: Long,
        revealPhoneEnabled: Boolean,
        hideOutsideBusinessHours: Boolean,
        businessStartHour: Int,
        businessEndHour: Int,
        maxRevealsPerHour: Int,
    ): ShopContactPrivacyEntity {
        require(businessStartHour in 0..23) { "businessStartHour must be 0..23" }
        require(businessEndHour in 0..23) { "businessEndHour must be 0..23" }
        require(maxRevealsPerHour in 1..200) { "maxRevealsPerHour must be 1..200" }
        val existing = contactPrivacyRepository.findById(shopLocationId).orElse(null)
            ?: ShopContactPrivacyEntity(shopLocationId = shopLocationId)
        existing.revealPhoneEnabled = revealPhoneEnabled
        existing.hideOutsideBusinessHours = hideOutsideBusinessHours
        existing.businessStartHour = businessStartHour
        existing.businessEndHour = businessEndHour
        existing.maxRevealsPerHour = maxRevealsPerHour
        existing.updatedAt = OffsetDateTime.now(clock)
        return contactPrivacyRepository.save(existing)
    }

    @Transactional(readOnly = true)
    fun requestPhoneReveal(
        requesterUserId: Long,
        shopLocationId: Long,
        rawPhone: String,
    ): PhoneRevealDecision {
        val policy = contactPrivacyRepository.findById(shopLocationId).orElse(null)
            ?: ShopContactPrivacyEntity(shopLocationId = shopLocationId)

        if (!ContactPrivacyEvaluator.isPhoneRevealAllowedNow(
                revealPhoneEnabled = policy.revealPhoneEnabled,
                hideOutsideBusinessHours = policy.hideOutsideBusinessHours,
                businessStartHour = policy.businessStartHour,
                businessEndHour = policy.businessEndHour,
                clock = clock,
            )
        ) {
            return PhoneRevealDecision(
                allowed = false,
                maskedOrPhone = null,
                reasonFa = "نمایش شماره تماس این فروشگاه در حال حاضر غیرفعال یا خارج از ساعات کاری است.",
            )
        }

        val key = "$requesterUserId:$shopLocationId"
        val now = Instant.now(clock)
        val cutoff = now.minusSeconds(3600)
        val queue = revealWindows.computeIfAbsent(key) { ArrayDeque() }
        synchronized(queue) {
            while (queue.isNotEmpty() && queue.first().isBefore(cutoff)) {
                queue.removeFirst()
            }
            if (queue.size >= policy.maxRevealsPerHour) {
                return PhoneRevealDecision(
                    allowed = false,
                    maskedOrPhone = null,
                    reasonFa = "سقف مجاز مشاهده شماره تماس در این ساعت تکمیل شده است.",
                )
            }
            queue.addLast(now)
        }
        return PhoneRevealDecision(allowed = true, maskedOrPhone = rawPhone, reasonFa = null)
    }

    @Transactional
    fun createSafeDealIntent(
        buyerUserId: Long,
        sellerUserId: Long,
        shopLocationId: Long,
        offerId: Long?,
        amountMinorUnits: Long,
        idempotencyKey: String,
    ): SafeDealIntentEntity {
        require(buyerUserId != sellerUserId) { "Buyer and seller must differ" }
        require(amountMinorUnits > 0L) { "Amount must be positive IRR minor units" }
        require(idempotencyKey.isNotBlank()) { "idempotencyKey is required" }

        if (!partnerEscrowEnabled || !escrowPartnerAdapter.isEnabled()) {
            throw IllegalStateException(
                "Partner Safe Deal escrow is disabled (fail-closed) until a licensed escrow partner is enabled."
            )
        }

        safeDealRepository.findByIdempotencyKey(idempotencyKey)?.let { return it }

        val partnerResp = escrowPartnerAdapter.initiateEscrow(
            EscrowPartnerRequest(
                buyerUserId = buyerUserId,
                sellerUserId = sellerUserId,
                shopLocationId = shopLocationId,
                amountMinorUnits = amountMinorUnits,
                idempotencyKey = idempotencyKey,
            ),
        )

        val now = OffsetDateTime.now(clock)
        return safeDealRepository.save(
            SafeDealIntentEntity(
                buyerUserId = buyerUserId,
                sellerUserId = sellerUserId,
                shopLocationId = shopLocationId,
                offerId = offerId,
                amountMinorUnits = amountMinorUnits,
                currency = "IRR",
                status = SafeDealStatus.OFFERED.name,
                partnerCode = partnerResp.partnerCode,
                partnerRef = partnerResp.partnerRef,
                idempotencyKey = idempotencyKey,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    @Transactional
    fun transitionSafeDeal(
        intentId: Long,
        actorUserId: Long,
        targetStatus: SafeDealStatus,
        idempotencyKey: String,
    ): SafeDealIntentEntity {
        val intent = safeDealRepository.findById(intentId)
            .orElseThrow { NoSuchElementException("SafeDealIntent $intentId not found") }
        if (actorUserId != intent.buyerUserId && actorUserId != intent.sellerUserId) {
            throw ChatAccessDeniedException(intentId)
        }
        val current = SafeDealStatus.valueOf(intent.status)
        SafeDealStateMachine.requireTransition(current, targetStatus)

        if (targetStatus == SafeDealStatus.RELEASED) {
            val ref = intent.partnerRef ?: throw IllegalStateException("Missing partnerRef")
            escrowPartnerAdapter.releaseEscrow(ref, idempotencyKey)
        } else if (targetStatus == SafeDealStatus.REFUNDED) {
            val ref = intent.partnerRef ?: throw IllegalStateException("Missing partnerRef")
            escrowPartnerAdapter.refundEscrow(ref, idempotencyKey)
        }

        intent.status = targetStatus.name
        intent.updatedAt = OffsetDateTime.now(clock)
        return safeDealRepository.save(intent)
    }

    @Transactional(readOnly = true)
    fun listMySafeDeals(userId: Long): List<SafeDealIntentEntity> =
        safeDealRepository.findAllByBuyerUserIdOrSellerUserIdOrderByCreatedAtDesc(userId, userId)
}
