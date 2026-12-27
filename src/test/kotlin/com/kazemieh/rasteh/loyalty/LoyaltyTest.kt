package com.kazemieh.rasteh.loyalty

import com.kazemieh.rasteh.loyalty.application.LoyaltyService
import com.kazemieh.rasteh.loyalty.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Optional

class LoyaltyTest {
    @Test
    fun `enforces idempotent stamps, blocks early redeem, and prevents self-referral`() {
        val progRepo = mockk<ShopStampProgramRepository>()
        val cardRepo = mockk<UserStampCardRepository>()
        val ledgerRepo = mockk<StampLedgerEventRepository>()
        val refRepo = mockk<NeighborhoodReferralRepository>()

        every { progRepo.findById(1L) } returns Optional.of(ShopStampProgramEntity(id = 1L, shopLocationId = 2L, requiredStamps = 5, active = true))
        val card = UserStampCardEntity(id = 9L, programId = 1L, shopLocationId = 2L, userId = 10L, stampsEarned = 2)
        every { cardRepo.findByProgramIdAndUserId(1L, 10L) } returns card
        every { ledgerRepo.existsByIdempotencyKey("dup-key") } returns true
        every { ledgerRepo.existsByIdempotencyKey("rdm-1") } returns false

        val service = LoyaltyService(progRepo, cardRepo, ledgerRepo, refRepo)
        val same = service.earnStamp(1L, 10L, "dup-key")
        assertEquals(2, same.stampsEarned)

        assertThrows(IllegalArgumentException::class.java) { service.redeemReward(1L, 10L, "rdm-1") }
        assertThrows(IllegalArgumentException::class.java) { service.registerReferral(10L, 10L, "CODE") }
    }
}
