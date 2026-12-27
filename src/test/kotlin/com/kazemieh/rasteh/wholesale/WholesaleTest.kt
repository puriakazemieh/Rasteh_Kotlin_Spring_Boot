package com.kazemieh.rasteh.wholesale

import com.kazemieh.rasteh.wholesale.application.WholesaleService
import com.kazemieh.rasteh.wholesale.domain.*
import com.kazemieh.rasteh.wholesale.persistence.B2bProformaInvoiceEntity
import com.kazemieh.rasteh.wholesale.persistence.B2bProformaInvoiceRepository
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional

class WholesaleTest {
    @Test
    fun `validates descending MOQ tiers, exact Long IRR proforma totals, and blocks expired acceptance`() {
        val tiers = listOf(WholesaleTierPoint(10, 900_000L), WholesaleTierPoint(50, 800_000L))
        assertDoesNotThrow { WholesalePricingEngine.validateTiers(tiers) }
        assertEquals(1_000_000L, WholesalePricingEngine.selectUnitPriceMinorUnits(1_000_000L, tiers, 5))
        assertEquals(900_000L, WholesalePricingEngine.selectUnitPriceMinorUnits(1_000_000L, tiers, 12))
        assertEquals(800_000L, WholesalePricingEngine.selectUnitPriceMinorUnits(1_000_000L, tiers, 60))

        assertThrows(IllegalArgumentException::class.java) {
            WholesalePricingEngine.validateTiers(listOf(WholesaleTierPoint(10, 800_000L), WholesaleTierPoint(50, 900_000L)))
        }

        val totals = WholesalePricingEngine.calculateProformaTotals(
            listOf(ProformaLineInput(1L, "کابل", 10, 900_000L)),
            taxRatePercent = 10,
        )
        assertEquals(9_000_000L, totals.subtotalMinorUnits)
        assertEquals(900_000L, totals.taxMinorUnits)
        assertEquals(9_900_000L, totals.totalMinorUnits)

        val now = Instant.parse("2026-06-01T10:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val pfRepo = mockk<B2bProformaInvoiceRepository>()
        val expiredPf = B2bProformaInvoiceEntity(
            id = 5L, buyerUserId = 10L, status = ProformaStatus.ISSUED.name,
            validUntil = OffsetDateTime.ofInstant(now.minusSeconds(10), ZoneOffset.UTC),
        )
        every { pfRepo.findById(5L) } returns Optional.of(expiredPf)
        every { pfRepo.save(any()) } answers { firstArg() }

        val service = WholesaleService(mockk(relaxed = true), pfRepo, clock)
        assertThrows(IllegalStateException::class.java) { service.acceptProforma(5L, 10L) }
        assertEquals(ProformaStatus.EXPIRED.name, expiredPf.status)
    }
}
