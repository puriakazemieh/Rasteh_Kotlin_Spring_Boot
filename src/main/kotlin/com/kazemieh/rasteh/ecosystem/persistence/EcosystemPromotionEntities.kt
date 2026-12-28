package com.kazemieh.rasteh.ecosystem.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "sponsored_placements")
class SponsoredPlacementEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "offer_id", nullable = false)
    var offerId: Long = 0,

    @Column(name = "placement_type", nullable = false, length = 32)
    var placementType: String = "LADDER",

    @Column(name = "starts_at", nullable = false)
    var startsAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "ends_at", nullable = false)
    var endsAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "active", nullable = false)
    var active: Boolean = true,

    @Column(name = "impressions_count", nullable = false)
    var impressionsCount: Long = 0,

    @Column(name = "valid_clicks_count", nullable = false)
    var validClicksCount: Long = 0,

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "local_flash_deals")
class LocalFlashDealEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "offer_id", nullable = false)
    var offerId: Long = 0,

    @Column(name = "reference_base_price_minor_units", nullable = false)
    var referenceBasePriceMinorUnits: Long = 0,

    @Column(name = "deal_price_minor_units", nullable = false)
    var dealPriceMinorUnits: Long = 0,

    @Column(name = "discount_percent", nullable = false)
    var discountPercent: Int = 0,

    @Column(name = "starts_at", nullable = false)
    var startsAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "ends_at", nullable = false)
    var endsAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "active", nullable = false)
    var active: Boolean = true,

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "ecosystem_partners")
class EcosystemPartnerEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "name", nullable = false, length = 160)
    var name: String = "",

    @Column(name = "client_id", nullable = false, unique = true, length = 128)
    var clientId: String = "",

    @Column(name = "client_secret_hash", nullable = false, length = 128)
    var clientSecretHash: String = "",

    @Column(name = "allowed_scopes_json", nullable = false, columnDefinition = "TEXT")
    var allowedScopesJson: String = "[]",

    @Column(name = "webhook_url", length = 1024)
    var webhookUrl: String? = null,

    @Column(name = "active", nullable = false)
    var active: Boolean = true,

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "partner_installations")
class PartnerInstallationEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "partner_id", nullable = false)
    var partnerId: Long = 0,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "granted_scopes_json", nullable = false, columnDefinition = "TEXT")
    var grantedScopesJson: String = "[]",

    @Column(name = "consented_by_user_id", nullable = false)
    var consentedByUserId: Long = 0,

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "revoked_at")
    var revokedAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "partner_audit_logs")
class PartnerAuditLogEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "partner_id", nullable = false)
    var partnerId: Long = 0,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "scope_used", nullable = false, length = 64)
    var scopeUsed: String = "",

    @Column(name = "action", nullable = false, length = 128)
    var action: String = "",

    @Column(name = "outcome", nullable = false, length = 32)
    var outcome: String = "",

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

interface SponsoredPlacementRepository : JpaRepository<SponsoredPlacementEntity, Long> {
    fun findAllByShopLocationIdOrderByCreatedAtDesc(shopLocationId: Long): List<SponsoredPlacementEntity>
    fun findAllByActiveTrueAndStartsAtLessThanEqualAndEndsAtGreaterThanEqual(
        nowStart: OffsetDateTime,
        nowEnd: OffsetDateTime,
    ): List<SponsoredPlacementEntity>
    fun findAllByActiveTrueAndEndsAtBefore(now: OffsetDateTime): List<SponsoredPlacementEntity>
}

interface LocalFlashDealRepository : JpaRepository<LocalFlashDealEntity, Long> {
    fun findAllByActiveTrueAndEndsAtAfterOrderByDiscountPercentDesc(now: OffsetDateTime): List<LocalFlashDealEntity>
    fun findAllByActiveTrueAndEndsAtBefore(now: OffsetDateTime): List<LocalFlashDealEntity>
}

interface EcosystemPartnerRepository : JpaRepository<EcosystemPartnerEntity, Long>

interface PartnerInstallationRepository : JpaRepository<PartnerInstallationEntity, Long> {
    fun findAllByShopLocationIdAndRevokedAtIsNull(shopLocationId: Long): List<PartnerInstallationEntity>
    fun findFirstByPartnerIdAndShopLocationIdAndRevokedAtIsNull(
        partnerId: Long,
        shopLocationId: Long,
    ): PartnerInstallationEntity?
}

interface PartnerAuditLogRepository : JpaRepository<PartnerAuditLogEntity, Long> {
    fun findTop50ByShopLocationIdOrderByCreatedAtDesc(shopLocationId: Long): List<PartnerAuditLogEntity>
}
