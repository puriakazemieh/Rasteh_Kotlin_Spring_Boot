package com.kazemieh.rasteh.waitlist

import com.kazemieh.rasteh.waitlist.application.WaitlistService
import com.kazemieh.rasteh.waitlist.domain.CheckInQrHasher
import com.kazemieh.rasteh.waitlist.persistence.*
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Optional

class WaitlistTest {
    @Test
    fun `prevents duplicate active waitlist ticket and enforces QR check-in cap`() {
        val ticketRepo = mockk<ShopWaitlistTicketRepository>()
        val offerRepo = mockk<ShopCheckInOfferRepository>()
        val redemptionRepo = mockk<ShopCheckInRedemptionRepository>()
        val service = WaitlistService(ticketRepo, offerRepo, redemptionRepo)

        every { ticketRepo.existsByShopLocationIdAndUserIdAndStatusIn(1L, 10L, any()) } returns true
        assertThrows(IllegalArgumentException::class.java) {
            service.joinWaitlist(1L, 10L)
        }

        val offer = ShopCheckInOfferEntity(
            id = 5L,
            shopLocationId = 1L,
            qrSecretHash = CheckInQrHasher.sha256Hex("QR-SECRET-OK"),
            maxRedemptionsPerUser = 1,
            active = true,
        )
        every { offerRepo.findById(5L) } returns Optional.of(offer)
        every { redemptionRepo.countByOfferIdAndUserId(5L, 10L) } returns 1L
        assertThrows(SecurityException::class.java) {
            service.redeemCheckInOffer(5L, 10L, "WRONG-QR")
        }
        assertThrows(IllegalArgumentException::class.java) {
            service.redeemCheckInOffer(5L, 10L, "QR-SECRET-OK")
        }
    }
}
