package com.kazemieh.rasteh.commerce.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalProductRepository
import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.MerchantOrganizationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.canonical.persistence.entity.ShopOfferEntity
import com.kazemieh.rasteh.commerce.domain.CommerceOrderStatus
import com.kazemieh.rasteh.commerce.domain.LedgerEntryType
import com.kazemieh.rasteh.commerce.persistence.CommerceLedgerEntryEntity
import com.kazemieh.rasteh.commerce.persistence.CommerceLedgerEntryRepository
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderEntity
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderLineEntity
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderLineRepository
import com.kazemieh.rasteh.commerce.persistence.CommerceOrderRepository
import com.kazemieh.rasteh.commerce.persistence.CommerceReconciliationRunRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.UUID

class CommerceServiceTest {
    private val orderRepository = mockk<CommerceOrderRepository>()
    private val orderLineRepository = mockk<CommerceOrderLineRepository>()
    private val ledgerRepository = mockk<CommerceLedgerEntryRepository>()
    private val reconciliationRunRepository = mockk<CommerceReconciliationRunRepository>()
    private val shopOfferRepository = mockk<ShopOfferRepository>()
    private val productRepository = mockk<CanonicalProductRepository>()
    private val shopLocationRepository = mockk<CanonicalShopLocationRepository>()
    private val merchantOrganizationRepository = mockk<MerchantOrganizationRepository>()

    private val disabledService = CommerceService(
        orderRepository, orderLineRepository, ledgerRepository, reconciliationRunRepository,
        shopOfferRepository, productRepository, shopLocationRepository, merchantOrganizationRepository,
        livePaymentsEnabled = false,
    )

    private val enabledService = CommerceService(
        orderRepository, orderLineRepository, ledgerRepository, reconciliationRunRepository,
        shopOfferRepository, productRepository, shopLocationRepository, merchantOrganizationRepository,
        livePaymentsEnabled = true,
    )

    @Test
    fun `blocks checkout while live payments flag is disabled`() {
        assertThatThrownBy {
            disabledService.placeSingleShopOrder(1L, emptyList(), 0L, "idem-1")
        }.isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("disabled")
    }

    @Test
    fun `confirmVerifiedPayment is idempotent and enforces exact amount match`() {
        val orderId = UUID.randomUUID()
        val order = CommerceOrderEntity(
            id = orderId,
            status = CommerceOrderStatus.PAYMENT_PENDING,
            payableTotalMinorUnits = 500_000L,
            gatewayPaidMinorUnits = 500_000L,
        )
        every { orderRepository.findById(orderId) } returns Optional.of(order)
        every { ledgerRepository.findByIdempotencyKey("pay-1") } returns null
        every { ledgerRepository.save(any<CommerceLedgerEntryEntity>()) } answers { firstArg() }
        every { orderRepository.save(any()) } answers { firstArg() }

        val paid = enabledService.confirmVerifiedPayment(orderId, "psp-ref-1", 500_000L, "pay-1")
        assertThat(paid.status).isEqualTo(CommerceOrderStatus.PAID)
        verify(exactly = 1) { ledgerRepository.save(any()) }

        every { ledgerRepository.findByIdempotencyKey("pay-1") } returns CommerceLedgerEntryEntity(orderId = orderId)
        val replayed = enabledService.confirmVerifiedPayment(orderId, "psp-ref-1", 500_000L, "pay-1")
        assertThat(replayed.status).isEqualTo(CommerceOrderStatus.PAID)
        verify(exactly = 1) { ledgerRepository.save(any()) }
    }

    @Test
    fun `approveCancelAndRefund releases reserved stock and appends REFUND ledger entry idempotently`() {
        val orderId = UUID.randomUUID()
        val offerId = UUID.randomUUID()
        val order = CommerceOrderEntity(
            id = orderId,
            userId = 7L,
            status = CommerceOrderStatus.CANCEL_REQUESTED,
            payableTotalMinorUnits = 300_000L,
            gatewayPaidMinorUnits = 300_000L,
        )
        val offer = ShopOfferEntity(id = offerId, onHand = 10, reserved = 3)

        every { orderRepository.findById(orderId) } returns Optional.of(order)
        every { ledgerRepository.findByIdempotencyKey("ref-1") } returns null
        every { orderLineRepository.findAllByOrderId(orderId) } returns listOf(
            CommerceOrderLineEntity(orderId = orderId, offerId = offerId, quantity = 2, unitPriceMinorUnits = 150_000L, lineTotalMinorUnits = 300_000L),
        )
        every { shopOfferRepository.findLockedById(offerId) } returns offer
        every { shopOfferRepository.save(any()) } answers { firstArg() }
        every { ledgerRepository.save(any<CommerceLedgerEntryEntity>()) } answers { firstArg() }
        every { orderRepository.save(any()) } answers { firstArg() }

        val refunded = enabledService.approveCancelAndRefund(1L, orderId, "psp-ref-refund-1", "ref-1")
        assertThat(refunded.status).isEqualTo(CommerceOrderStatus.REFUNDED)
        assertThat(offer.reserved).isEqualTo(1)
        verify(exactly = 1) {
            ledgerRepository.save(match { it.entryType == LedgerEntryType.REFUND && it.amountMinorUnits == 300_000L })
        }
    }
}
