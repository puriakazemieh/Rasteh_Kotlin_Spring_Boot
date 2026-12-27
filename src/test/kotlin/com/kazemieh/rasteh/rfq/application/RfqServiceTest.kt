package com.kazemieh.rasteh.rfq.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.MerchantOrganizationRepository
import com.kazemieh.rasteh.canonical.persistence.entity.MerchantOrganizationEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopLocationEntity
import com.kazemieh.rasteh.rfq.domain.RfqQuoteStatus
import com.kazemieh.rasteh.rfq.domain.RfqStatus
import com.kazemieh.rasteh.rfq.persistence.RfqQuoteEntity
import com.kazemieh.rasteh.rfq.persistence.RfqQuoteRepository
import com.kazemieh.rasteh.rfq.persistence.RfqRequestEntity
import com.kazemieh.rasteh.rfq.persistence.RfqRequestRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID

class RfqServiceTest {
    private val rfqRepository = mockk<RfqRequestRepository>()
    private val quoteRepository = mockk<RfqQuoteRepository>()
    private val shopLocationRepository = mockk<CanonicalShopLocationRepository>()
    private val merchantOrganizationRepository = mockk<MerchantOrganizationRepository>()
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-27T12:00:00Z"), ZoneOffset.UTC)

    private val service = RfqService(
        rfqRepository = rfqRepository,
        quoteRepository = quoteRepository,
        shopLocationRepository = shopLocationRepository,
        merchantOrganizationRepository = merchantOrganizationRepository,
        clock = fixedClock,
    )

    @Test
    fun `createRfq is idempotent on client idempotency key`() {
        val existing = RfqRequestEntity(userId = 7L, title = "کابل ۲.۵", idempotencyKey = "rfq-1")
        every { rfqRepository.findByIdempotencyKey("rfq-1") } returns existing

        val res = service.createRfq(7L, 1L, null, null, "کابل ۲.۵", null, 2, "rfq-1")
        assertThat(res).isSameAs(existing)
        verify(exactly = 0) { rfqRepository.save(any()) }
    }

    @Test
    fun `blocks self-quote and non-owner shop quote submission`() {
        val rfqId = UUID.randomUUID()
        val shopId = UUID.randomUUID()
        val orgId = UUID.randomUUID()

        every { shopLocationRepository.findById(shopId) } returns Optional.of(ShopLocationEntity(id = shopId, merchantOrganizationId = orgId))
        every { merchantOrganizationRepository.findById(orgId) } returns Optional.of(MerchantOrganizationEntity(id = orgId, ownerUserId = 7L))
        every { rfqRepository.findLockedById(rfqId) } returns RfqRequestEntity(
            id = rfqId,
            userId = 7L,
            status = RfqStatus.OPEN,
            expiresAt = OffsetDateTime.now(fixedClock).plusHours(10),
        )

        assertThatThrownBy { service.submitQuote(99L, rfqId, shopId, 500_000L, null) }
            .isInstanceOf(SecurityException::class.java)

        assertThatThrownBy { service.submitQuote(7L, rfqId, shopId, 500_000L, null) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("own RFQ")
    }

    @Test
    fun `acceptQuote atomically accepts winning quote and declines competitors`() {
        val rfqId = UUID.randomUUID()
        val q1 = RfqQuoteEntity(id = UUID.randomUUID(), rfqId = rfqId, priceMinorUnits = 400_000L, validUntil = OffsetDateTime.now(fixedClock).plusHours(5))
        val q2 = RfqQuoteEntity(id = UUID.randomUUID(), rfqId = rfqId, priceMinorUnits = 450_000L, validUntil = OffsetDateTime.now(fixedClock).plusHours(5))
        val rfq = RfqRequestEntity(id = rfqId, userId = 7L, status = RfqStatus.QUOTED)

        every { rfqRepository.findLockedById(rfqId) } returns rfq
        every { quoteRepository.findAllByRfqIdOrderByPriceMinorUnitsAsc(rfqId) } returns listOf(q1, q2)
        every { quoteRepository.saveAll(any<List<RfqQuoteEntity>>()) } answers { firstArg() }
        every { rfqRepository.save(any()) } answers { firstArg() }

        val result = service.acceptQuote(7L, rfqId, q1.id)
        assertThat(result.rfq.status).isEqualTo(RfqStatus.ACCEPTED)
        assertThat(result.rfq.acceptedQuoteId).isEqualTo(q1.id)
        assertThat(q1.status).isEqualTo(RfqQuoteStatus.ACCEPTED)
        assertThat(q2.status).isEqualTo(RfqQuoteStatus.DECLINED)
    }
}
