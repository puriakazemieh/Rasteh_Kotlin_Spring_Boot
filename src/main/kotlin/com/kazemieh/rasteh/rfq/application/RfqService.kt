package com.kazemieh.rasteh.rfq.application

import com.kazemieh.rasteh.canonical.persistence.CanonicalShopLocationRepository
import com.kazemieh.rasteh.canonical.persistence.MerchantOrganizationRepository
import com.kazemieh.rasteh.rfq.domain.RfqQuoteStatus
import com.kazemieh.rasteh.rfq.domain.RfqStateMachine
import com.kazemieh.rasteh.rfq.domain.RfqStatus
import com.kazemieh.rasteh.rfq.persistence.RfqQuoteEntity
import com.kazemieh.rasteh.rfq.persistence.RfqQuoteRepository
import com.kazemieh.rasteh.rfq.persistence.RfqRequestEntity
import com.kazemieh.rasteh.rfq.persistence.RfqRequestRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime
import java.util.UUID

data class RfqWithQuotesView(
    val rfq: RfqRequestEntity,
    val quotes: List<RfqQuoteEntity>,
)

@Service
class RfqService(
    private val rfqRepository: RfqRequestRepository,
    private val quoteRepository: RfqQuoteRepository,
    private val shopLocationRepository: CanonicalShopLocationRepository,
    private val merchantOrganizationRepository: MerchantOrganizationRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional
    fun createRfq(
        userId: Long,
        cityId: Long?,
        clusterId: UUID?,
        categoryId: Long?,
        title: String,
        description: String?,
        quantity: Int,
        idempotencyKey: String,
        ttlHours: Long = 48,
    ): RfqRequestEntity {
        val cleanKey = idempotencyKey.trim()
        require(cleanKey.isNotEmpty()) { "idempotencyKey must not be blank" }
        require(title.isNotBlank()) { "title must not be blank" }
        require(quantity > 0) { "quantity must be positive" }

        rfqRepository.findByIdempotencyKey(cleanKey.take(120))?.let {
            require(it.userId == userId) { "RFQ request key is already used" }
            return it
        }

        return rfqRepository.save(
            RfqRequestEntity(
                userId = userId,
                cityId = cityId,
                clusterId = clusterId,
                categoryId = categoryId,
                title = title.trim().take(180),
                description = description?.trim()?.take(2000),
                quantity = quantity,
                status = RfqStatus.OPEN,
                expiresAt = OffsetDateTime.now(clock).plusHours(ttlHours.coerceIn(1, 168)),
                idempotencyKey = cleanKey.take(120),
            ),
        )
    }

    @Transactional
    fun submitQuote(
        merchantUserId: Long,
        rfqId: UUID,
        shopLocationId: UUID,
        priceMinorUnits: Long,
        availabilityNote: String?,
        validHours: Long = 24,
        shippingMinorUnits: Long = 0,
        unitPriceMinorUnits: Long? = null,
    ): RfqQuoteEntity {
        require(priceMinorUnits >= 0L) { "priceMinorUnits must not be negative" }
        val ownerId = resolveShopOwnerId(shopLocationId)
        if (ownerId != merchantUserId) {
            throw SecurityException("Only the shop owner may submit quotes for shop $shopLocationId")
        }

        val rfq = rfqRepository.findLockedById(rfqId)
            ?: throw NoSuchElementException("RFQ not found: $rfqId")
        RfqStateMachine.requireNotSelfQuote(rfq.userId, merchantUserId)
        require(rfq.status == RfqStatus.OPEN || rfq.status == RfqStatus.QUOTED) {
            "RFQ is no longer accepting quotes (${rfq.status})"
        }
        require(rfq.expiresAt.isAfter(OffsetDateTime.now(clock))) { "RFQ has expired" }

        require(shippingMinorUnits in 0..9_999_999_999)
        val subtotal = unitPriceMinorUnits?.let {
            require(it in 1..9_999_999_999)
            Math.multiplyExact(it, rfq.quantity.toLong())
        } ?: priceMinorUnits
        require(subtotal in 0..(9_999_999_999 - shippingMinorUnits))
        val validUntil = OffsetDateTime.now(clock).plusHours(validHours.coerceIn(1, 72))
        val existing = quoteRepository.findByRfqIdAndShopLocationId(rfqId, shopLocationId)
        val savedQuote = if (existing != null) {
            require(existing.status == RfqQuoteStatus.SUBMITTED) { "Quote can no longer be edited" }
            existing.priceMinorUnits = subtotal
            existing.shippingMinorUnits = shippingMinorUnits
            existing.availabilityNote = availabilityNote?.trim()?.take(1000)
            existing.validUntil = validUntil
            quoteRepository.save(existing)
        } else {
            quoteRepository.save(
                RfqQuoteEntity(
                    rfqId = rfqId,
                    shopLocationId = shopLocationId,
                    responderUserId = merchantUserId,
                    priceMinorUnits = subtotal,
                    shippingMinorUnits = shippingMinorUnits,
                    availabilityNote = availabilityNote?.trim()?.take(1000),
                    validUntil = validUntil,
                    status = RfqQuoteStatus.SUBMITTED,
                ),
            )
        }

        if (rfq.status == RfqStatus.OPEN) {
            RfqStateMachine.requireTransition(rfq.status, RfqStatus.QUOTED)
            rfq.status = RfqStatus.QUOTED
            rfqRepository.save(rfq)
        }
        return savedQuote
    }

    /**
     * Atomically accepts one quote and declines all competing quotes on the same RFQ.
     */
    @Transactional
    fun acceptQuote(requesterUserId: Long, rfqId: UUID, quoteId: UUID): RfqWithQuotesView {
        val rfq = rfqRepository.findLockedById(rfqId)
            ?: throw NoSuchElementException("RFQ not found: $rfqId")
        if (rfq.userId != requesterUserId) {
            throw SecurityException("Only the RFQ requester may accept a quote")
        }
        RfqStateMachine.requireTransition(rfq.status, RfqStatus.ACCEPTED)

        val quotes = quoteRepository.findAllByRfqIdOrderByPriceMinorUnitsAsc(rfqId)
        val target = quotes.firstOrNull { it.id == quoteId }
            ?: throw NoSuchElementException("Quote $quoteId not found on RFQ $rfqId")
        require(target.status == RfqQuoteStatus.SUBMITTED) { "Quote is not in SUBMITTED status" }
        require(target.validUntil.isAfter(OffsetDateTime.now(clock))) { "Selected quote has expired" }

        quotes.forEach { q ->
            q.status = if (q.id == quoteId) RfqQuoteStatus.ACCEPTED else RfqQuoteStatus.DECLINED
        }
        quoteRepository.saveAll(quotes)

        rfq.status = RfqStatus.ACCEPTED
        rfq.acceptedQuoteId = quoteId
        val savedRfq = rfqRepository.save(rfq)
        return RfqWithQuotesView(rfq = savedRfq, quotes = quotes)
    }

    fun getRfqWithQuotes(userId: Long, rfqId: UUID): RfqWithQuotesView {
        val rfq = rfqRepository.findById(rfqId).orElseThrow { NoSuchElementException("RFQ not found") }
        if (rfq.userId != userId) throw SecurityException("Not authorized to view this RFQ")
        return RfqWithQuotesView(rfq, quoteRepository.findAllByRfqIdOrderByPriceMinorUnitsAsc(rfqId))
    }

    fun listMyRfqs(userId: Long): List<RfqRequestEntity> =
        rfqRepository.findAllByUserIdOrderByCreatedAtDesc(userId)

    fun listOpenClusterRfqs(clusterId: UUID): List<RfqRequestEntity> =
        rfqRepository.findAllByClusterIdAndStatusInOrderByCreatedAtDesc(
            clusterId,
            listOf(RfqStatus.OPEN, RfqStatus.QUOTED),
        )

    @Transactional
    fun expireOverdueRfqs(): Int {
        val overdue = rfqRepository.findAllByStatusInAndExpiresAtBefore(
            listOf(RfqStatus.OPEN, RfqStatus.QUOTED),
            OffsetDateTime.now(clock),
        )
        overdue.forEach { it.status = RfqStatus.EXPIRED }
        if (overdue.isNotEmpty()) rfqRepository.saveAll(overdue)
        return overdue.size
    }

    private fun resolveShopOwnerId(shopLocationId: UUID): Long? {
        val shop = shopLocationRepository.findById(shopLocationId).orElse(null) ?: return null
        return merchantOrganizationRepository.findById(shop.merchantOrganizationId).map { it.ownerUserId }.orElse(null)
    }
}
