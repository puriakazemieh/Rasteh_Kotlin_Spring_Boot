package com.kazemieh.rasteh.shared.scheduling

import com.kazemieh.rasteh.chattools.persistence.ChatOfferCardRepository
import com.kazemieh.rasteh.ecosystem.persistence.LocalFlashDealRepository
import com.kazemieh.rasteh.ecosystem.persistence.SponsoredPlacementRepository
import com.kazemieh.rasteh.substitution.domain.SubstitutionStatus
import com.kazemieh.rasteh.substitution.persistence.SubstitutionProposalRepository
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

/**
 * Periodic lifecycle cleanup for time-bounded benchmark entities:
 * - Ended flash deals (`local_flash_deals`)
 * - Ended sponsored placements (`sponsored_placements`)
 * - Expired pending substitution proposals (`substitution_proposals`)
 * - Expired sent chat offer cards (`chat_offer_cards`)
 */
@Component
class BenchmarkLifecycleScheduler(
    private val flashDealRepository: LocalFlashDealRepository,
    private val sponsoredPlacementRepository: SponsoredPlacementRepository,
    private val substitutionProposalRepository: SubstitutionProposalRepository,
    private val chatOfferCardRepository: ChatOfferCardRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelayString = "\${app.lifecycle.expiry-sweep-ms:60000}")
    @Transactional
    fun runExpirySweepScheduled() {
        val now = OffsetDateTime.now(clock)
        val deals = expireEndedFlashDeals(now)
        val placements = expireEndedSponsoredPlacements(now)
        val subs = expirePendingSubstitutions(now)
        val cards = expirePendingOfferCards(now)
        if (deals + placements + subs + cards > 0) {
            log.info(
                "Benchmark lifecycle sweep expired: flashDeals={}, placements={}, substitutions={}, offerCards={}",
                deals,
                placements,
                subs,
                cards,
            )
        }
    }

    @Transactional
    fun expireEndedFlashDeals(now: OffsetDateTime = OffsetDateTime.now(clock)): Int {
        val expired = flashDealRepository.findAllByActiveTrueAndEndsAtBefore(now)
        expired.forEach { it.active = false }
        if (expired.isNotEmpty()) flashDealRepository.saveAll(expired)
        return expired.size
    }

    @Transactional
    fun expireEndedSponsoredPlacements(now: OffsetDateTime = OffsetDateTime.now(clock)): Int {
        val expired = sponsoredPlacementRepository.findAllByActiveTrueAndEndsAtBefore(now)
        expired.forEach { it.active = false }
        if (expired.isNotEmpty()) sponsoredPlacementRepository.saveAll(expired)
        return expired.size
    }

    @Transactional
    fun expirePendingSubstitutions(now: OffsetDateTime = OffsetDateTime.now(clock)): Int {
        val expired = substitutionProposalRepository.findAllByStatusAndExpiresAtBefore(SubstitutionStatus.PENDING.name, now)
        expired.forEach {
            it.status = SubstitutionStatus.EXPIRED.name
            it.decidedAt = now
        }
        if (expired.isNotEmpty()) substitutionProposalRepository.saveAll(expired)
        return expired.size
    }

    @Transactional
    fun expirePendingOfferCards(now: OffsetDateTime = OffsetDateTime.now(clock)): Int {
        val expired = chatOfferCardRepository.findAllByStatusAndExpiresAtBefore("SENT", now)
        expired.forEach { it.status = "EXPIRED" }
        if (expired.isNotEmpty()) chatOfferCardRepository.saveAll(expired)
        return expired.size
    }
}
