package com.kazemieh.rasteh.safety

import com.kazemieh.rasteh.safety.application.ChatSafetyService
import com.kazemieh.rasteh.safety.domain.*
import com.kazemieh.rasteh.safety.persistence.*
import com.kazemieh.rasteh.shared.error.ChatAccessDeniedException
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Optional

class ChatSafetyTest {

    @Test
    fun `scanner detects phishing links, deposit requests, and card numbers without false positives`() {
        val phishing = ChatSafetyScanner.scan("برای پرداخت کلیک کنید https://shaparak-pay.xyz/dargah")
        assertTrue(phishing.flagged)
        assertEquals(SafetySeverity.HIGH, phishing.highestSeverity)
        assertTrue(phishing.findings.any { it.ruleCode == SafetyRuleCode.PHISHING_PAYMENT_LINK })

        val deposit = ChatSafetyScanner.scan("لطفا ۵۰۰ تومن بیعانه کارت به کارت کنید تا نگه دارم")
        assertTrue(deposit.flagged)
        assertTrue(deposit.findings.any { it.ruleCode == SafetyRuleCode.ADVANCE_DEPOSIT_REQUEST })

        val card = ChatSafetyScanner.scan("شماره کارت من ۶۰۳۷-۹۹۱۸-۱۲۳۴-۵۶۷۸ هست")
        assertTrue(card.flagged)
        assertTrue(card.findings.any { it.ruleCode == SafetyRuleCode.SUSPICIOUS_CARD_NUMBER })

        val normal1 = ChatSafetyScanner.scan("سلام این کالا الان توی مغازه موجوده؟")
        val normal2 = ChatSafetyScanner.scan("ساعت ۵ عصر میام حضوری تحویل بگیرم، ممنون")
        assertFalse(normal1.flagged)
        assertFalse(normal2.flagged)
    }

    @Test
    fun `two-way block throws ChatAccessDeniedException`() {
        val blockRepo = mockk<ChatUserBlockRepository>()
        every { blockRepo.existsByBlockerUserIdAndBlockedUserId(10L, 20L) } returns false
        every { blockRepo.existsByBlockerUserIdAndBlockedUserId(20L, 10L) } returns true

        val service = ChatSafetyService(
            blockRepository = blockRepo,
            flagRepository = mockk(relaxed = true),
            contactPrivacyRepository = mockk(relaxed = true),
            safeDealRepository = mockk(relaxed = true),
            escrowPartnerAdapter = FailClosedEscrowPartnerAdapter(),
            partnerEscrowEnabled = false,
        )

        assertThrows(ChatAccessDeniedException::class.java) {
            service.assertNotBlocked(10L, 20L)
        }
    }

    @Test
    fun `safe deal is fail-closed by default and enforces valid transitions`() {
        val service = ChatSafetyService(
            blockRepository = mockk(relaxed = true),
            flagRepository = mockk(relaxed = true),
            contactPrivacyRepository = mockk(relaxed = true),
            safeDealRepository = mockk(relaxed = true),
            escrowPartnerAdapter = FailClosedEscrowPartnerAdapter(),
            partnerEscrowEnabled = false,
        )

        val ex = assertThrows(IllegalStateException::class.java) {
            service.createSafeDealIntent(
                buyerUserId = 1L,
                sellerUserId = 2L,
                shopLocationId = 3L,
                offerId = 4L,
                amountMinorUnits = 5_000_000L,
                idempotencyKey = "sd-1",
            )
        }
        assertTrue(ex.message!!.contains("fail-closed"))

        assertTrue(SafeDealStateMachine.canTransition(SafeDealStatus.OFFERED, SafeDealStatus.FUNDED))
        assertTrue(SafeDealStateMachine.canTransition(SafeDealStatus.FUNDED, SafeDealStatus.DELIVERED))
        assertTrue(SafeDealStateMachine.canTransition(SafeDealStatus.DELIVERED, SafeDealStatus.RELEASED))
        assertFalse(SafeDealStateMachine.canTransition(SafeDealStatus.RELEASED, SafeDealStatus.REFUNDED))
    }

    @Test
    fun `contact privacy hides phone outside business hours and enforces hourly rate limit`() {
        val privacyRepo = mockk<ShopContactPrivacyRepository>()
        // 2026-06-01T20:00:00Z = 23:30 Asia/Tehran (outside 9..21)
        val lateClock = Clock.fixed(Instant.parse("2026-06-01T20:00:00Z"), ZoneOffset.UTC)
        every { privacyRepo.findById(5L) } returns Optional.of(
            ShopContactPrivacyEntity(
                shopLocationId = 5L,
                revealPhoneEnabled = true,
                hideOutsideBusinessHours = true,
                businessStartHour = 9,
                businessEndHour = 21,
                maxRevealsPerHour = 1,
            ),
        )

        val lateService = ChatSafetyService(
            blockRepository = mockk(relaxed = true),
            flagRepository = mockk(relaxed = true),
            contactPrivacyRepository = privacyRepo,
            safeDealRepository = mockk(relaxed = true),
            escrowPartnerAdapter = FailClosedEscrowPartnerAdapter(),
            clock = lateClock,
        )
        assertFalse(lateService.requestPhoneReveal(1L, 5L, "02112345678").allowed)

        // 2026-06-01T08:00:00Z = 11:30 Asia/Tehran (inside 9..21)
        val dayClock = Clock.fixed(Instant.parse("2026-06-01T08:00:00Z"), ZoneOffset.UTC)
        val dayService = ChatSafetyService(
            blockRepository = mockk(relaxed = true),
            flagRepository = mockk(relaxed = true),
            contactPrivacyRepository = privacyRepo,
            safeDealRepository = mockk(relaxed = true),
            escrowPartnerAdapter = FailClosedEscrowPartnerAdapter(),
            clock = dayClock,
        )
        assertTrue(dayService.requestPhoneReveal(1L, 5L, "02112345678").allowed)
        // Second call within same hour exceeds maxRevealsPerHour=1
        assertFalse(dayService.requestPhoneReveal(1L, 5L, "02112345678").allowed)
    }
}
