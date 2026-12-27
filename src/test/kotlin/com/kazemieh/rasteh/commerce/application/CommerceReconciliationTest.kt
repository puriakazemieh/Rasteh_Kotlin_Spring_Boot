package com.kazemieh.rasteh.commerce.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalProductRepository
import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.MerchantOrganizationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.commerce.domain.CommerceOrderStatus
import com.kazemieh.rasteh.commerce.domain.LedgerEntryType
import com.kazemieh.rasteh.commerce.persistence.CommerceLedgerEntryEntity
import com.kazemieh.rasteh.commerce.persistence.CommerceLedgerEntryRepository
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderEntity
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderLineRepository
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderRepository
import com.kazemieh.rasteh.commerce.persistence.CommerceReconciliationRunRepository
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class CommerceReconciliationTest {
    private val orderRepository = mockk<CommerceOrderRepository>()
    private val orderLineRepository = mockk<CommerceOrderLineRepository>()
    private val ledgerRepository = mockk<CommerceLedgerEntryRepository>()
    private val reconciliationRunRepository = mockk<CommerceReconciliationRunRepository>()
    private val service = CommerceService(
        orderRepository = orderRepository,
        orderLineRepository = orderLineRepository,
        ledgerRepository = ledgerRepository,
        reconciliationRunRepository = reconciliationRunRepository,
        shopOfferRepository = mockk<ShopOfferRepository>(),
        productRepository = mockk<CanonicalProductRepository>(),
        shopLocationRepository = mockk<CanonicalShopLocationRepository>(),
        merchantOrganizationRepository = mockk<MerchantOrganizationRepository>(),
        livePaymentsEnabled = false,
    )

    @Test
    fun `detects mismatch when paid order ledger sum differs from payable total`() {
        val balancedOrderId = UUID.randomUUID()
        val mismatchedOrderId = UUID.randomUUID()

        every { orderRepository.findAll() } returns listOf(
            CommerceOrderEntity(id = balancedOrderId, status = CommerceOrderStatus.PAID, payableTotalMinorUnits = 500_000L),
            CommerceOrderEntity(id = mismatchedOrderId, status = CommerceOrderStatus.PAID, payableTotalMinorUnits = 500_000L),
        )
        every { ledgerRepository.findAllByOrderIdOrderByCreatedAtAsc(balancedOrderId) } returns listOf(
            CommerceLedgerEntryEntity(orderId = balancedOrderId, entryType = LedgerEntryType.CHARGE, amountMinorUnits = 500_000L),
        )
        every { ledgerRepository.findAllByOrderIdOrderByCreatedAtAsc(mismatchedOrderId) } returns listOf(
            CommerceLedgerEntryEntity(orderId = mismatchedOrderId, entryType = LedgerEntryType.CHARGE, amountMinorUnits = 300_000L),
        )
        every { reconciliationRunRepository.save(any()) } answers { firstArg() }

        val run = service.runReconciliation()
        assertThat(run.checkedOrders).isEqualTo(2)
        assertThat(run.mismatchedOrders).isEqualTo(1)
        assertThat(run.status).isEqualTo("MISMATCH_DETECTED")
    }
}
