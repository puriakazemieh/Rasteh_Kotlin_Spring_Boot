package com.kazemieh.rasteh.commerce.domain

import com.kazemieh.rasteh.canonical.domain.SaleMode
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.UUID

class CommerceDomainTest {
    @Test
    fun `rejects multi-shop cart non-buyable and stale offers`() {
        val shopA = UUID.randomUUID()
        val shopB = UUID.randomUUID()

        assertThatThrownBy {
            ExactPricingCalculator.priceSingleShopCart(
                listOf(
                    CartOfferLine(UUID.randomUUID(), shopA, "A", SaleMode.BUYABLE, true, false, 100_000L, 5, 1),
                    CartOfferLine(UUID.randomUUID(), shopB, "B", SaleMode.BUYABLE, true, false, 100_000L, 5, 1),
                ),
            )
        }.hasMessageContaining("Multi-shop")

        assertThatThrownBy {
            ExactPricingCalculator.priceSingleShopCart(
                listOf(CartOfferLine(UUID.randomUUID(), shopA, "A", SaleMode.SHOWCASE, true, false, null, 5, 1)),
            )
        }.hasMessageContaining("BUYABLE")

        assertThatThrownBy {
            ExactPricingCalculator.priceSingleShopCart(
                listOf(CartOfferLine(UUID.randomUUID(), shopA, "A", SaleMode.BUYABLE, true, true, 100_000L, 5, 1)),
            )
        }.hasMessageContaining("stale")
    }

    @Test
    fun `computes exact integer split between wallet and gateway remainder`() {
        val shop = UUID.randomUUID()
        val breakdown = ExactPricingCalculator.priceSingleShopCart(
            items = listOf(
                CartOfferLine(UUID.randomUUID(), shop, "کابل", SaleMode.BUYABLE, true, false, 250_000L, 10, 2),
                CartOfferLine(UUID.randomUUID(), shop, "کلید", SaleMode.BUYABLE, true, false, 100_000L, 5, 1),
            ),
            walletPaidMinorUnits = 150_000L,
        )

        assertThat(breakdown.payableTotalMinorUnits).isEqualTo(600_000L)
        assertThat(breakdown.walletPaidMinorUnits).isEqualTo(150_000L)
        assertThat(breakdown.gatewayPaidMinorUnits).isEqualTo(450_000L)
    }

    @Test
    fun `enforces order state machine and reconciliation invariants`() {
        assertThat(CommerceStateMachine.canTransition(CommerceOrderStatus.PLACED, CommerceOrderStatus.PAYMENT_PENDING)).isTrue()
        assertThat(CommerceStateMachine.canTransition(CommerceOrderStatus.COMPLETED, CommerceOrderStatus.CANCELLED)).isFalse()

        assertThat(
            CommerceReconciliationEvaluator.isBalanced(
                status = CommerceOrderStatus.PAID,
                payableTotalMinorUnits = 500_000L,
                entries = listOf(LedgerEntryAmount(LedgerEntryType.CHARGE, 500_000L)),
            ),
        ).isTrue()

        assertThat(
            CommerceReconciliationEvaluator.isBalanced(
                status = CommerceOrderStatus.PAID,
                payableTotalMinorUnits = 500_000L,
                entries = listOf(LedgerEntryAmount(LedgerEntryType.CHARGE, 400_000L)),
            ),
        ).isFalse()

        assertThat(
            CommerceReconciliationEvaluator.isBalanced(
                status = CommerceOrderStatus.REFUNDED,
                payableTotalMinorUnits = 500_000L,
                entries = listOf(
                    LedgerEntryAmount(LedgerEntryType.CHARGE, 500_000L),
                    LedgerEntryAmount(LedgerEntryType.REFUND, 500_000L),
                ),
            ),
        ).isTrue()
    }
}
