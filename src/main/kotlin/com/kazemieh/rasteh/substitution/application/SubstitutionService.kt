package com.kazemieh.rasteh.substitution.application

import com.kazemieh.rasteh.substitution.domain.SubstitutionPolicy
import com.kazemieh.rasteh.substitution.domain.SubstitutionPolicyGuard
import com.kazemieh.rasteh.substitution.domain.SubstitutionStatus
import com.kazemieh.rasteh.substitution.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

@Service
class SubstitutionService(
    private val preferenceRepository: OrderSubstitutionPreferenceRepository,
    private val proposalRepository: SubstitutionProposalRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional
    fun setPreference(orderId: Long, buyerUserId: Long, policy: SubstitutionPolicy): OrderSubstitutionPreferenceEntity =
        preferenceRepository.save(OrderSubstitutionPreferenceEntity(orderId, buyerUserId, policy.name))

    @Transactional
    fun proposeSubstitution(
        orderId: Long,
        shopLocationId: Long,
        originalOfferId: Long,
        proposedOfferId: Long,
        proposedTitleFa: String,
        originalPriceMinorUnits: Long,
        proposedPriceMinorUnits: Long,
        expiresAt: OffsetDateTime,
    ): SubstitutionProposalEntity {
        val now = OffsetDateTime.now(clock)
        require(expiresAt.isAfter(now)) { "expiresAt must be in the future" }
        val delta = SubstitutionPolicyGuard.computeDeltaMinorUnits(originalPriceMinorUnits, proposedPriceMinorUnits)
        val policy = preferenceRepository.findById(orderId).orElse(null)
            ?.let { SubstitutionPolicy.valueOf(it.policy) }
            ?: SubstitutionPolicy.ASK_BUYER

        val initialStatus = if (SubstitutionPolicyGuard.canAutoApprove(policy, delta)) {
            SubstitutionStatus.APPROVED
        } else {
            SubstitutionStatus.PENDING
        }

        return proposalRepository.save(
            SubstitutionProposalEntity(
                orderId = orderId,
                shopLocationId = shopLocationId,
                originalOfferId = originalOfferId,
                proposedOfferId = proposedOfferId,
                proposedTitleFa = proposedTitleFa.trim().take(200),
                originalPriceMinorUnits = originalPriceMinorUnits,
                proposedPriceMinorUnits = proposedPriceMinorUnits,
                priceDeltaMinorUnits = delta,
                status = initialStatus.name,
                expiresAt = expiresAt,
                decidedAt = if (initialStatus == SubstitutionStatus.APPROVED) now else null,
                createdAt = now,
            ),
        )
    }

    @Transactional
    fun decideProposal(proposalId: Long, approve: Boolean): SubstitutionProposalEntity {
        val proposal = proposalRepository.findById(proposalId)
            .orElseThrow { NoSuchElementException("Substitution proposal $proposalId not found") }
        require(proposal.status == SubstitutionStatus.PENDING.name) {
            "Proposal is already finalized with status ${proposal.status}"
        }
        val now = OffsetDateTime.now(clock)
        if (!proposal.expiresAt.isAfter(now)) {
            proposal.status = SubstitutionStatus.EXPIRED.name
            proposal.decidedAt = now
            proposalRepository.save(proposal)
            throw IllegalStateException("Substitution proposal has expired")
        }
        proposal.status = if (approve) SubstitutionStatus.APPROVED.name else SubstitutionStatus.REJECTED.name
        proposal.decidedAt = now
        return proposalRepository.save(proposal)
    }

    @Transactional(readOnly = true)
    fun listByOrder(orderId: Long): List<SubstitutionProposalEntity> =
        proposalRepository.findAllByOrderIdOrderByCreatedAtDesc(orderId)
}
