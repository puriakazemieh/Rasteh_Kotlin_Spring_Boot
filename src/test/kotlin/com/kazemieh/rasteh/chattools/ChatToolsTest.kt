package com.kazemieh.rasteh.chattools

import com.kazemieh.rasteh.chattools.application.ChatToolsService
import com.kazemieh.rasteh.chattools.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional

class ChatToolsTest {
    @Test
    fun `blocks phishing quick reply, sends away message only when closed, and expires offer cards`() {
        val now = Instant.parse("2026-06-01T10:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val autoRepo = mockk<MerchantChatAutomationRepository>()
        val cardRepo = mockk<ChatOfferCardRepository>()
        every { autoRepo.findById(5L) } returns Optional.of(MerchantChatAutomationEntity(5L, true, "الان بسته‌ایم"))
        every { cardRepo.save(any()) } answers { firstArg() }

        val service = ChatToolsService(mockk(relaxed = true), autoRepo, cardRepo, clock)
        assertThrows(IllegalArgumentException::class.java) {
            service.addQuickReply(5L, "pay", "پرداخت", "بیعانه کارت به کارت کنید https://shaparak-pay.xyz")
        }
        assertNull(service.evaluateAwayAutoReply(5L, isShopOpenNow = true))
        assertEquals("الان بسته‌ایم", service.evaluateAwayAutoReply(5L, isShopOpenNow = false))

        val expiredCard = ChatOfferCardEntity(id = 8L, status = "SENT", expiresAt = OffsetDateTime.ofInstant(now.minusSeconds(10), ZoneOffset.UTC))
        every { cardRepo.findById(8L) } returns Optional.of(expiredCard)
        assertThrows(IllegalStateException::class.java) { service.acceptOfferCard(8L) }
        assertEquals("EXPIRED", expiredCard.status)
    }
}
