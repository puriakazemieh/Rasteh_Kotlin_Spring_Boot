package com.kazemieh.rasteh.identity.persistence.entity

import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(
    name = "refresh_tokens",
    indexes = [
        Index(name = "idx_refresh_tokens_user", columnList = "user_id"),
        Index(name = "uq_refresh_tokens_hash", columnList = "token_hash", unique = true),
    ]
)
class RefreshTokenEntity(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    var user: UserEntity? = null,

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    var tokenHash: String = "",

    @Column(name = "expires_at", nullable = false)
    var expiresAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "revoked_at")
    var revokedAt: OffsetDateTime? = null,

    @Column(name = "session_id", nullable = false)
    var sessionId: UUID = UUID.randomUUID(),

    @Column(name = "client_kind", nullable = false, length = 20)
    var clientKind: String = "UNKNOWN",

    @Column(name = "session_started_at", nullable = false)
    var sessionStartedAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "otp_verified_phone")
    var otpVerifiedPhone: String? = null,

    @Column(nullable = false)
    var rotated: Boolean = false,

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: OffsetDateTime? = null,
)