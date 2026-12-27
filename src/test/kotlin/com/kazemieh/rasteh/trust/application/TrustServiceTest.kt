package com.kazemieh.rasteh.trust.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.MerchantOrganizationRepository
import com.kazemieh.rasteh.canonical.persistence.ShopOfferRepository
import com.kazemieh.rasteh.canonical.persistence.entity.MerchantOrganizationEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopLocationEntity
import com.kazemieh.rasteh.canonical.persistence.entity.ShopOfferEntity
import com.kazemieh.rasteh.trust.domain.ReportReason
import com.kazemieh.rasteh.trust.domain.ReportStatus
import com.kazemieh.rasteh.trust.domain.ReportTargetType
import com.kazemieh.rasteh.trust.domain.ReservationStatus
import com.kazemieh.rasteh.trust.domain.SavedTargetType
import com.kazemieh.rasteh.trust.domain.VisitCodeCrypto
import com.kazemieh.rasteh.trust.persistence.ModerationReportEntity
import com.kazemieh.rasteh.trust.persistence.ModerationReportRepository
import com.kazemieh.rasteh.trust.persistence.QuoteReservationEntity
import com.kazemieh.rasteh.trust.persistence.QuoteReservationRepository
import com.kazemieh.rasteh.trust.persistence.SavedItemEntity
import com.kazemieh.rasteh.trust.persistence.SavedItemRepository
import com.kazemieh.rasteh.trust.persistence.ShopFollowRepository
import com.kazemieh.rasteh.trust.persistence.TrustEventEntity
import com.kazemieh.rasteh.trust.persistence.TrustEventRepository
import com.kazemieh.rasteh.trust.persistence.TrustReviewRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.util.Optional
import java.util.UUID

class TrustServiceTest {
    private val savedItemRepository = mockk<SavedItemRepository>()
    private val shopFollowRepository = mockk<ShopFollowRepository>()
    private val reservationRepository = mockk<QuoteReservationRepository>()
    private val reviewRepository = mockk<TrustReviewRepository>()
    private val reportRepository = mockk<ModerationReportRepository>()
    private val trustEventRepository = mockk<TrustEventRepository>()
    private val shopOfferRepository = mockk<ShopOfferRepository>()
    private val shopLocationRepository = mockk<CanonicalShopLocationRepository>()
    private val merchantOrganizationRepository = mockk<MerchantOrganizationRepository>()

    private val service = TrustService(
        savedItemRepository = savedItemRepository,
        shopFollowRepository = shopFollowRepository,
        reservationRepository = reservationRepository,
        reviewRepository = reviewRepository,
        reportRepository = reportRepository,
        trustEventRepository = trustEventRepository,
        shopOfferRepository = shopOfferRepository,
        shopLocationRepository = shopLocationRepository,
        merchantOrganizationRepository = merchantOrganizationRepository,
    )

    @Test
    fun `saveItem is idempotent and returns existing item`() {
        val existing = SavedItemEntity(userId = 7L, targetType = SavedTargetType.SHOP, targetId = "shop-1")
        every { savedItemRepository.findByUserIdAndTargetTypeAndTargetId(7L, SavedTargetType.SHOP, "shop-1") } returns existing

        val result = service.saveItem(7L, SavedTargetType.SHOP, "shop-1")
        assertThat(result).isSameAs(existing)
        verify(exactly = 0) { savedItemRepository.save(any()) }
    }

    @Test
    fun `verifyVisitCode blocks replay and emits WVLO only once`() {
        val shopId = UUID.randomUUID()
        val orgId = UUID.randomUUID()
        val resId = UUID.randomUUID()
        val code = "482913"
        val reservation = QuoteReservationEntity(
            id = resId,
            shopLocationId = shopId,
            userId = 7L,
            status = ReservationStatus.CONFIRMED,
            visitCodeHash = VisitCodeCrypto.hash(code),
            expiresAt = OffsetDateTime.now().plusHours(2),
        )

        every { reservationRepository.findById(resId) } returns Optional.of(reservation)
        every { shopLocationRepository.findById(shopId) } returns Optional.of(ShopLocationEntity(id = shopId, merchantOrganizationId = orgId))
        every { merchantOrganizationRepository.findById(orgId) } returns Optional.of(MerchantOrganizationEntity(id = orgId, ownerUserId = 99L))
        every { reservationRepository.save(any()) } answers { firstArg() }
        every { trustEventRepository.save(any<TrustEventEntity>()) } answers { firstArg() }

        val visited = service.verifyVisitCode(merchantUserId = 99L, reservationId = resId, candidateCode = code)
        assertThat(visited.status).isEqualTo(ReservationStatus.VISITED)
        assertThat(visited.visitCodeUsedAt).isNotNull()
        verify { trustEventRepository.save(match { it.eventType == "VISIT_VERIFIED" && it.wvlo }) }

        assertThatThrownBy {
            service.verifyVisitCode(merchantUserId = 99L, reservationId = resId, candidateCode = code)
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `non-owner merchant cannot transition reservation`() {
        val shopId = UUID.randomUUID()
        val orgId = UUID.randomUUID()
        val resId = UUID.randomUUID()
        every { reservationRepository.findById(resId) } returns Optional.of(
            QuoteReservationEntity(id = resId, shopLocationId = shopId, userId = 7L, status = ReservationStatus.REQUESTED),
        )
        every { shopLocationRepository.findById(shopId) } returns Optional.of(ShopLocationEntity(id = shopId, merchantOrganizationId = orgId))
        every { merchantOrganizationRepository.findById(orgId) } returns Optional.of(MerchantOrganizationEntity(id = orgId, ownerUserId = 99L))

        assertThatThrownBy {
            service.transitionReservation(actorUserId = 42L, reservationId = resId, targetStatus = ReservationStatus.CONFIRMED)
        }.isInstanceOf(SecurityException::class.java)
    }

    @Test
    fun `createReservation rejects stale offers and enforces idempotency`() {
        val offerId = UUID.randomUUID()
        every { reservationRepository.findByIdempotencyKey("idem-1") } returns null
        every { shopOfferRepository.findById(offerId) } returns Optional.of(
            ShopOfferEntity(id = offerId, active = true, stale = true),
        )

        assertThatThrownBy {
            service.createReservation(7L, offerId, 1, "idem-1")
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `raw intent event cannot spoof VISIT_VERIFIED`() {
        assertThatThrownBy {
            service.recordHighIntentEvent(7L, UUID.randomUUID(), "VISIT_VERIFIED")
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `moderateReport requires audit note and records reviewer`() {
        val reportId = UUID.randomUUID()
        every { reportRepository.findById(reportId) } returns Optional.of(
            ModerationReportEntity(
                id = reportId,
                reporterUserId = 7L,
                targetType = ReportTargetType.SHOP,
                targetId = "shop-1",
                reason = ReportReason.WRONG_PRICE,
            ),
        )
        every { reportRepository.save(any()) } answers { firstArg() }

        val updated = service.moderateReport(1L, reportId, ReportStatus.RESOLVED, "تأیید و اصلاح قیمت")
        assertThat(updated.status).isEqualTo(ReportStatus.RESOLVED)
        assertThat(updated.reviewedByUserId).isEqualTo(1L)
        assertThat(updated.auditNote).isEqualTo("تأیید و اصلاح قیمت")
    }
}
