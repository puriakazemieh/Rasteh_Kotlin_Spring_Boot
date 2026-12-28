package com.kazemieh.rasteh.scorecard.application

import com.kazemieh.rasteh.platform.application.PlatformService
import com.kazemieh.rasteh.platform.domain.ModerationQueueType
import com.kazemieh.rasteh.platform.domain.ModerationSeverity
import com.kazemieh.rasteh.scorecard.domain.*
import com.kazemieh.rasteh.scorecard.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

@Service
class SellerScorecardService(
    private val snapshotRepository: SellerHealthSnapshotRepository,
    private val badgeRepository: ShopTrustBadgeRepository,
    private val claimRepository: GuaranteeClaimRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val platformService: PlatformService? = null,
) {
    @Transactional
    fun computeAndSaveSnapshot(
        shopLocationId: Long,
        freshOffersCount: Int,
        totalOffersCount: Int,
        responseMedianMinutes: Int,
        oosCancelCount: Int,
        totalOrdersCount: Int,
        verifiedVisits30d: Int,
    ): SellerHealthSnapshotEntity {
        val openComplaints = claimRepository.countByShopLocationIdAndStatusIn(
            shopLocationId,
            listOf(GuaranteeClaimStatus.OPEN.name, GuaranteeClaimStatus.INVESTIGATING.name),
        ).toInt()

        val metrics = SellerScorecardCalculator.compute(
            freshOffersCount = freshOffersCount,
            totalOffersCount = totalOffersCount,
            responseMedianMinutes = responseMedianMinutes,
            oosCancelCount = oosCancelCount,
            totalOrdersCount = totalOrdersCount,
            verifiedVisits30d = verifiedVisits30d,
            openComplaintsCount = openComplaints,
        )

        val now = OffsetDateTime.now(clock)
        val entity = snapshotRepository.findById(shopLocationId).orElse(null)
            ?: SellerHealthSnapshotEntity(shopLocationId = shopLocationId)
        entity.freshnessSlaRate = metrics.freshnessSlaRate
        entity.responseMedianMinutes = metrics.responseMedianMinutes
        entity.oosCancelRate = metrics.oosCancelRate
        entity.verifiedVisits30d = metrics.verifiedVisits30d
        entity.openComplaintsCount = metrics.openComplaintsCount
        entity.tier = metrics.tier.name
        entity.computedAt = now
        return snapshotRepository.save(entity)
    }

    @Transactional
    fun grantBadge(
        shopLocationId: Long,
        badgeType: TrustBadgeType,
        reviewerUserId: Long,
        expiresAt: OffsetDateTime? = null,
    ): ShopTrustBadgeEntity {
        val now = OffsetDateTime.now(clock)
        val existing = badgeRepository.findByShopLocationIdAndBadgeType(shopLocationId, badgeType.name)
            ?: ShopTrustBadgeEntity(shopLocationId = shopLocationId, badgeType = badgeType.name)
        existing.verifiedAt = now
        existing.expiresAt = expiresAt
        existing.reviewerUserId = reviewerUserId
        return badgeRepository.save(existing)
    }

    @Transactional(readOnly = true)
    fun getPublicTrustCard(shopLocationId: Long): PublicTrustCardResponse {
        val now = OffsetDateTime.now(clock)
        val snapshot = snapshotRepository.findById(shopLocationId).orElse(null)
            ?: SellerHealthSnapshotEntity(shopLocationId = shopLocationId, computedAt = now)

        val activeBadges = badgeRepository.findAllByShopLocationId(shopLocationId)
            .filter { it.expiresAt == null || it.expiresAt!!.isAfter(now) }
            .map { PublicTrustBadge(badgeType = it.badgeType, verifiedAt = it.verifiedAt, expiresAt = it.expiresAt) }

        val metrics = SellerScorecardCalculator.compute(
            freshOffersCount = (snapshot.freshnessSlaRate * 100).toInt(),
            totalOffersCount = 100,
            responseMedianMinutes = snapshot.responseMedianMinutes,
            oosCancelCount = (snapshot.oosCancelRate * 100).toInt(),
            totalOrdersCount = 100,
            verifiedVisits30d = snapshot.verifiedVisits30d,
            openComplaintsCount = snapshot.openComplaintsCount,
        )

        return PublicTrustCardResponse(
            shopLocationId = shopLocationId,
            tier = SellerTier.valueOf(snapshot.tier),
            freshnessSlaRate = snapshot.freshnessSlaRate,
            responseMedianMinutes = snapshot.responseMedianMinutes,
            oosCancelRate = snapshot.oosCancelRate,
            verifiedVisits30d = snapshot.verifiedVisits30d,
            openComplaintsCount = snapshot.openComplaintsCount,
            activeBadges = activeBadges,
            rankingReasons = metrics.rankingReasons,
            computedAt = snapshot.computedAt,
        )
    }

    @Transactional
    fun openGuaranteeClaim(
        userId: Long,
        shopLocationId: Long,
        referenceType: GuaranteeReferenceType,
        referenceId: Long,
        reason: String,
    ): GuaranteeClaimEntity {
        require(reason.isNotBlank()) { "Guarantee claim reason is required" }
        val now = OffsetDateTime.now(clock)
        val saved = claimRepository.save(
            GuaranteeClaimEntity(
                userId = userId,
                shopLocationId = shopLocationId,
                referenceType = referenceType.name,
                referenceId = referenceId,
                reason = reason.trim(),
                status = GuaranteeClaimStatus.OPEN.name,
                resolutionNote = "",
                createdAt = now,
                updatedAt = now,
            ),
        )
        platformService?.let { ps ->
            runCatching {
                ps.openModerationCase(
                    queueType = ModerationQueueType.REPORT,
                    targetId = "guarantee-claim:${saved.id ?: referenceId}",
                    severity = ModerationSeverity.HIGH,
                    auditNote = "Guarantee claim for shop $shopLocationId: ${reason.trim().take(200)}",
                )
            }
        }
        return saved
    }

    @Transactional
    fun updateGuaranteeClaim(
        claimId: Long,
        status: GuaranteeClaimStatus,
        resolutionNote: String,
    ): GuaranteeClaimEntity {
        val claim = claimRepository.findById(claimId)
            .orElseThrow { NoSuchElementException("GuaranteeClaim $claimId not found") }
        claim.status = status.name
        claim.resolutionNote = resolutionNote.trim()
        claim.updatedAt = OffsetDateTime.now(clock)
        return claimRepository.save(claim)
    }

    @Transactional(readOnly = true)
    fun listMyClaims(userId: Long): List<GuaranteeClaimEntity> =
        claimRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
}
