package com.kazemieh.rasteh.wholesale.application

import com.kazemieh.rasteh.wholesale.domain.*
import com.kazemieh.rasteh.wholesale.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime
import java.util.UUID

@Service
class WholesaleService(
    private val tierRepository: WholesalePriceTierRepository,
    private val proformaRepository: B2bProformaInvoiceRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional
    fun saveTiers(
        offerId: Long,
        shopLocationId: Long,
        tiers: List<WholesaleTierPoint>,
    ): List<WholesalePriceTierEntity> {
        WholesalePricingEngine.validateTiers(tiers)
        return tiers.sortedBy { it.minQuantity }.map {
            tierRepository.save(
                WholesalePriceTierEntity(
                    offerId = offerId,
                    shopLocationId = shopLocationId,
                    minQuantity = it.minQuantity,
                    unitPriceMinorUnits = it.unitPriceMinorUnits,
                ),
            )
        }
    }

    @Transactional(readOnly = true)
    fun listTiers(offerId: Long): List<WholesalePriceTierEntity> =
        tierRepository.findAllByOfferIdOrderByMinQuantityAsc(offerId)

    @Transactional
    fun issueProforma(
        shopLocationId: Long,
        buyerUserId: Long,
        buyerBusinessName: String,
        lines: List<ProformaLineInput>,
        taxRatePercent: Int,
        validUntil: OffsetDateTime,
    ): B2bProformaInvoiceEntity {
        val now = OffsetDateTime.now(clock)
        require(validUntil.isAfter(now)) { "validUntil must be in the future" }
        val totals = WholesalePricingEngine.calculateProformaTotals(lines, taxRatePercent)
        val linesJson = lines.joinToString(prefix = "[", postfix = "]") {
            val escaped = it.titleFa.replace("\"", "\\\"")
            """{"offerId":${it.offerId},"titleFa":"$escaped","quantity":${it.quantity},"unitPriceMinorUnits":${it.unitPriceMinorUnits}}"""
        }
        return proformaRepository.save(
            B2bProformaInvoiceEntity(
                invoiceNumber = "PF-" + UUID.randomUUID().toString().take(8).uppercase(),
                shopLocationId = shopLocationId,
                buyerUserId = buyerUserId,
                buyerBusinessName = buyerBusinessName.trim(),
                linesJson = linesJson,
                subtotalMinorUnits = totals.subtotalMinorUnits,
                taxMinorUnits = totals.taxMinorUnits,
                totalMinorUnits = totals.totalMinorUnits,
                status = ProformaStatus.ISSUED.name,
                validUntil = validUntil,
                createdAt = now,
            ),
        )
    }

    @Transactional
    fun acceptProforma(proformaId: Long, buyerUserId: Long): B2bProformaInvoiceEntity {
        val pf = proformaRepository.findById(proformaId)
            .orElseThrow { NoSuchElementException("Proforma $proformaId not found") }
        if (pf.buyerUserId != buyerUserId) throw SecurityException("Only the buyer can accept this proforma")
        require(pf.status == ProformaStatus.ISSUED.name) { "Proforma status is ${pf.status}" }
        val now = OffsetDateTime.now(clock)
        if (!pf.validUntil.isAfter(now)) {
            pf.status = ProformaStatus.EXPIRED.name
            proformaRepository.save(pf)
            throw IllegalStateException("Proforma invoice has expired")
        }
        pf.status = ProformaStatus.ACCEPTED.name
        return proformaRepository.save(pf)
    }

    @Transactional(readOnly = true)
    fun listMyProformas(buyerUserId: Long): List<B2bProformaInvoiceEntity> =
        proformaRepository.findAllByBuyerUserIdOrderByCreatedAtDesc(buyerUserId)
}
