package com.kazemieh.rasteh.ecosystem.application

import com.kazemieh.rasteh.ecosystem.domain.*
import com.kazemieh.rasteh.ecosystem.persistence.*
import com.kazemieh.rasteh.pricing.persistence.OfferPriceHistoryRepository
import com.kazemieh.rasteh.shared.error.ShopAccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime
import java.util.UUID

data class PartnerRegisteredResponse(
    val partnerId: Long,
    val name: String,
    val clientId: String,
    val allowedScopes: List<String>,
    val oneTimeClientSecret: String,
)

@Service
class EcosystemPromotionService(
    private val placementRepository: SponsoredPlacementRepository,
    private val flashDealRepository: LocalFlashDealRepository,
    private val partnerRepository: EcosystemPartnerRepository,
    private val installationRepository: PartnerInstallationRepository,
    private val auditLogRepository: PartnerAuditLogRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val priceHistoryRepository: OfferPriceHistoryRepository? = null,
) {
    @Transactional
    fun createSponsoredPlacement(
        shopLocationId: Long,
        offerId: Long,
        shopVerified: Boolean,
        offerStale: Boolean,
        offerActive: Boolean,
        placementType: PlacementType,
        startsAt: OffsetDateTime,
        endsAt: OffsetDateTime,
    ): SponsoredPlacementEntity {
        PromotionEligibilityGuard.requireEligible(shopVerified, offerStale, offerActive)
        require(endsAt.isAfter(startsAt)) { "endsAt must be after startsAt" }
        return placementRepository.save(
            SponsoredPlacementEntity(
                shopLocationId = shopLocationId,
                offerId = offerId,
                placementType = placementType.name,
                startsAt = startsAt,
                endsAt = endsAt,
                active = true,
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional(readOnly = true)
    fun listShopPlacements(shopLocationId: Long): List<SponsoredPlacementEntity> =
        placementRepository.findAllByShopLocationIdOrderByCreatedAtDesc(shopLocationId)

    @Transactional
    fun createLocalFlashDeal(
        shopLocationId: Long,
        offerId: Long,
        shopVerified: Boolean,
        offerStale: Boolean,
        offerActive: Boolean,
        claimedBasePriceMinorUnits: Long,
        dealPriceMinorUnits: Long,
        historicalPricesMinorUnits: List<Long>,
        startsAt: OffsetDateTime,
        endsAt: OffsetDateTime,
    ): LocalFlashDealEntity {
        PromotionEligibilityGuard.requireEligible(shopVerified, offerStale, offerActive)
        require(endsAt.isAfter(startsAt)) { "endsAt must be after startsAt" }
        val discountPct = AntiFakeDiscountValidator.validateAndComputeDiscountPercent(
            claimedBasePriceMinorUnits = claimedBasePriceMinorUnits,
            dealPriceMinorUnits = dealPriceMinorUnits,
            historicalPricesMinorUnits = historicalPricesMinorUnits,
        )
        return flashDealRepository.save(
            LocalFlashDealEntity(
                shopLocationId = shopLocationId,
                offerId = offerId,
                referenceBasePriceMinorUnits = claimedBasePriceMinorUnits,
                dealPriceMinorUnits = dealPriceMinorUnits,
                discountPercent = discountPct,
                startsAt = startsAt,
                endsAt = endsAt,
                active = true,
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional
    fun createVerifiedFlashDealFromHistory(
        productId: UUID,
        shopLocationId: Long,
        offerId: Long,
        shopVerified: Boolean,
        offerStale: Boolean,
        offerActive: Boolean,
        claimedBasePriceMinorUnits: Long,
        dealPriceMinorUnits: Long,
        startsAt: OffsetDateTime,
        endsAt: OffsetDateTime,
        lookbackDays: Long = 30L,
    ): LocalFlashDealEntity {
        val repo = priceHistoryRepository
            ?: throw IllegalStateException("OfferPriceHistoryRepository is not wired")
        val since = OffsetDateTime.now(clock).minusDays(lookbackDays.coerceAtLeast(1L))
        val history = repo.findAllByProductIdAndRecordedAtAfterOrderByRecordedAtAsc(productId, since)
            .map { it.priceMinorUnits }
        return createLocalFlashDeal(
            shopLocationId = shopLocationId,
            offerId = offerId,
            shopVerified = shopVerified,
            offerStale = offerStale,
            offerActive = offerActive,
            claimedBasePriceMinorUnits = claimedBasePriceMinorUnits,
            dealPriceMinorUnits = dealPriceMinorUnits,
            historicalPricesMinorUnits = history,
            startsAt = startsAt,
            endsAt = endsAt,
        )
    }

    @Transactional(readOnly = true)
    fun listTodayFlashDeals(): List<LocalFlashDealEntity> =
        flashDealRepository.findAllByActiveTrueAndEndsAtAfterOrderByDiscountPercentDesc(OffsetDateTime.now(clock))

    @Transactional
    fun registerPartner(
        name: String,
        clientId: String,
        allowedScopes: List<String>,
        webhookUrl: String? = null,
    ): PartnerRegisteredResponse {
        require(name.isNotBlank() && clientId.isNotBlank()) { "name and clientId are required" }
        val validatedScopes = PartnerScopeGuard.validateScopes(allowedScopes)
        val rawSecret = PartnerScopeGuard.generateClientSecret()
        val saved = partnerRepository.save(
            EcosystemPartnerEntity(
                name = name.trim(),
                clientId = clientId.trim(),
                clientSecretHash = PartnerScopeGuard.sha256Hex(rawSecret),
                allowedScopesJson = encodeScopes(validatedScopes),
                webhookUrl = webhookUrl?.trim()?.takeIf { it.isNotEmpty() },
                active = true,
                createdAt = OffsetDateTime.now(clock),
            ),
        )
        return PartnerRegisteredResponse(
            partnerId = saved.id ?: 0L,
            name = saved.name,
            clientId = saved.clientId,
            allowedScopes = validatedScopes,
            oneTimeClientSecret = rawSecret,
        )
    }

    @Transactional
    fun installPartner(
        partnerId: Long,
        shopLocationId: Long,
        requestedScopes: List<String>,
        consentedByUserId: Long,
    ): PartnerInstallationEntity {
        val partner = partnerRepository.findById(partnerId)
            .orElseThrow { NoSuchElementException("Partner $partnerId not found") }
        require(partner.active) { "Partner is inactive" }
        val validated = PartnerScopeGuard.validateScopes(requestedScopes)
        val partnerAllowed = decodeScopes(partner.allowedScopesJson).toSet()
        require(validated.all { it in partnerAllowed }) {
            "Requested scopes exceed partner's allowed scopes"
        }

        val now = OffsetDateTime.now(clock)
        val installation = installationRepository.save(
            PartnerInstallationEntity(
                partnerId = partnerId,
                shopLocationId = shopLocationId,
                grantedScopesJson = encodeScopes(validated),
                consentedByUserId = consentedByUserId,
                createdAt = now,
                revokedAt = null,
            ),
        )
        auditLogRepository.save(
            PartnerAuditLogEntity(
                partnerId = partnerId,
                shopLocationId = shopLocationId,
                scopeUsed = validated.joinToString(","),
                action = "INSTALL_CONSENT",
                outcome = "ALLOWED",
                createdAt = now,
            ),
        )
        return installation
    }

    @Transactional
    fun revokeInstallation(
        installationId: Long,
        expectedShopLocationId: Long? = null,
    ): PartnerInstallationEntity {
        val installation = installationRepository.findById(installationId)
            .orElseThrow { NoSuchElementException("Installation $installationId not found") }
        if (expectedShopLocationId != null && installation.shopLocationId != expectedShopLocationId) {
            throw ShopAccessDeniedException(installation.shopLocationId)
        }
        val now = OffsetDateTime.now(clock)
        installation.revokedAt = now
        val saved = installationRepository.save(installation)
        auditLogRepository.save(
            PartnerAuditLogEntity(
                partnerId = installation.partnerId,
                shopLocationId = installation.shopLocationId,
                scopeUsed = "consent",
                action = "REVOKE_INSTALLATION",
                outcome = "REVOKED",
                createdAt = now,
            ),
        )
        return saved
    }

    @Transactional
    fun authorizePartnerAction(
        partnerId: Long,
        shopLocationId: Long,
        requiredScope: String,
        action: String,
    ) {
        val now = OffsetDateTime.now(clock)
        val installation = installationRepository.findFirstByPartnerIdAndShopLocationIdAndRevokedAtIsNull(
            partnerId,
            shopLocationId,
        )
        val granted = installation?.let { decodeScopes(it.grantedScopesJson).toSet() } ?: emptySet()
        val allowed = installation != null && requiredScope in granted

        auditLogRepository.save(
            PartnerAuditLogEntity(
                partnerId = partnerId,
                shopLocationId = shopLocationId,
                scopeUsed = requiredScope,
                action = action,
                outcome = if (allowed) "ALLOWED" else "DENIED",
                createdAt = now,
            ),
        )
        if (!allowed) {
            throw SecurityException("Partner $partnerId lacks active consent or scope '$requiredScope' for shop $shopLocationId")
        }
    }

    @Transactional(readOnly = true)
    fun listActiveInstallations(shopLocationId: Long): List<PartnerInstallationEntity> =
        installationRepository.findAllByShopLocationIdAndRevokedAtIsNull(shopLocationId)

    private fun encodeScopes(scopes: List<String>): String =
        scopes.joinToString(prefix = "[\"", separator = "\",\"", postfix = "\"]")

    private fun decodeScopes(json: String): List<String> =
        json.trim().removePrefix("[").removeSuffix("]")
            .split(",")
            .map { it.trim().removeSurrounding("\"") }
            .filter { it.isNotEmpty() }
}
