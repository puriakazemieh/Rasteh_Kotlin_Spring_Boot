package com.kazemieh.rasteh.integration

import com.kazemieh.rasteh.canonical.domain.SaleMode
import com.kazemieh.rasteh.ecosystem.application.EcosystemPromotionService
import com.kazemieh.rasteh.ecosystem.persistence.*
import com.kazemieh.rasteh.identity.persistence.entity.UserEntity
import com.kazemieh.rasteh.interaction.application.ChatService
import com.kazemieh.rasteh.interaction.persistence.ConversationRepository
import com.kazemieh.rasteh.interaction.persistence.MessageRepository
import com.kazemieh.rasteh.interaction.persistence.entity.ConversationEntity
import com.kazemieh.rasteh.interaction.persistence.entity.MessageEntity
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity
import com.kazemieh.rasteh.pricing.persistence.OfferPriceHistoryEntity
import com.kazemieh.rasteh.pricing.persistence.OfferPriceHistoryRepository
import com.kazemieh.rasteh.safety.application.ChatSafetyService
import com.kazemieh.rasteh.scorecard.domain.SellerScorecardCalculator
import com.kazemieh.rasteh.search.domain.SearchRankingReason
import com.kazemieh.rasteh.search.domain.SearchScoreInput
import com.kazemieh.rasteh.search.domain.SearchScorer
import com.kazemieh.rasteh.shared.error.ChatAccessDeniedException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID

class CrossModuleIntegrationTest {

    @Test
    fun `ChatService enforces ChatSafetyService block and scans outgoing messages`() {
        val convRepo = mockk<ConversationRepository>()
        val msgRepo = mockk<MessageRepository>()
        val safety = mockk<ChatSafetyService>(relaxed = true)
        val conv = ConversationEntity(
            id = 42L,
            customer = UserEntity(id = 10L),
            shop = ShopEntity(id = 5L, owner = UserEntity(id = 20L)),
        )
        every { convRepo.findById(42L) } returns Optional.of(conv)
        every { msgRepo.save(any()) } answers { firstArg<MessageEntity>().apply { id = 99L } }

        val chat = ChatService(
            conversationRepository = convRepo,
            messageRepository = msgRepo,
            shopRepository = mockk(relaxed = true),
            userRepository = mockk(relaxed = true),
            chatSafetyService = safety,
        )

        // Safe send triggers scanner
        chat.sendMessage(10L, false, 42L, "لطفا بیعانه بزنید")
        verify(exactly = 1) { safety.assertNotBlocked(10L, 20L) }
        verify(exactly = 1) { safety.scanAndRecordMessage(42L, 99L, 10L, "لطفا بیعانه بزنید") }

        // Blocked send rejects immediately
        every { safety.assertNotBlocked(10L, 20L) } throws ChatAccessDeniedException(20L)
        assertThrows(ChatAccessDeniedException::class.java) {
            chat.sendMessage(10L, false, 42L, "سلام")
        }
    }

    @Test
    fun `SellerScorecard health delta flows directly into SearchScorer ranking and reasons`() {
        val healthy = SellerScorecardCalculator.compute(95, 100, 10, 1, 100, 20, 0)
        val risky = SellerScorecardCalculator.compute(60, 100, 90, 25, 100, 2, 2)

        val healthyScore = SearchScorer.score(
            SearchScoreInput("کابل", "کابل", 1.0, true, false, SaleMode.BUYABLE, 10, sellerHealthDelta = healthy.searchScoreDelta),
        )
        val riskyScore = SearchScorer.score(
            SearchScoreInput("کابل", "کابل", 1.0, true, false, SaleMode.BUYABLE, 10, sellerHealthDelta = risky.searchScoreDelta),
        )

        assertTrue(healthyScore.score > riskyScore.score)
        assertTrue(SearchRankingReason.SELLER_HEALTH_HIGH in healthyScore.reasons)
        assertTrue(SearchRankingReason.SELLER_HEALTH_PENALTY in riskyScore.reasons)
    }

    @Test
    fun `EcosystemPromotionService verifies flash deal against real OfferPriceHistoryRepository`() {
        val now = Instant.parse("2026-06-01T10:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val productId = UUID.randomUUID()
        val historyRepo = mockk<OfferPriceHistoryRepository>()
        val dealRepo = mockk<LocalFlashDealRepository>()
        every {
            historyRepo.findAllByProductIdAndRecordedAtAfterOrderByRecordedAtAsc(productId, any())
        } returns listOf(
            OfferPriceHistoryEntity(productId = productId, priceMinorUnits = 10_000_000L),
            OfferPriceHistoryEntity(productId = productId, priceMinorUnits = 10_000_000L),
        )
        every { dealRepo.save(any()) } answers { firstArg() }

        val service = EcosystemPromotionService(
            placementRepository = mockk(relaxed = true),
            flashDealRepository = dealRepo,
            partnerRepository = mockk(relaxed = true),
            installationRepository = mockk(relaxed = true),
            auditLogRepository = mockk(relaxed = true),
            clock = clock,
            priceHistoryRepository = historyRepo,
        )

        val start = OffsetDateTime.ofInstant(now, ZoneOffset.UTC)
        val end = start.plusHours(6)
        // Fake inflated base price rejected using DB history
        assertThrows(IllegalArgumentException::class.java) {
            service.createVerifiedFlashDealFromHistory(productId, 1L, 2L, true, false, true, 15_000_000L, 9_500_000L, start, end)
        }
        // Genuine 20% discount approved
        val deal = service.createVerifiedFlashDealFromHistory(productId, 1L, 2L, true, false, true, 10_000_000L, 8_000_000L, start, end)
        assertEquals(20, deal.discountPercent)
    }
}
