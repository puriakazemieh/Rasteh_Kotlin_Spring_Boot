package com.kazemieh.rasteh.identity.application

import com.kazemieh.rasteh.identity.application.exception.InvalidCredentialsException
import com.kazemieh.rasteh.identity.persistence.RefreshTokenRepository
import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.identity.persistence.entity.RefreshTokenEntity
import com.kazemieh.rasteh.identity.persistence.entity.UserEntity
import com.kazemieh.rasteh.shared.error.NotFoundException
import com.kazemieh.rasteh.shared.security.jwt.JwtProperties
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.OffsetDateTime
import java.util.Base64
import java.util.HexFormat
import java.util.UUID

data class IssuedSession(val refreshToken: String, val sessionId: UUID)

data class AccountSession(
    val id: UUID,
    val client: String,
    val signedInAt: String,
    val lastRefreshedAt: String,
    val current: Boolean,
)

@Service
class RefreshTokenService(
    private val repo: RefreshTokenRepository,
    private val props: JwtProperties,
    private val users: UserRepository,
) {
    private val random = SecureRandom()

    private fun hash(raw: String): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8)))

    @Transactional
    fun issueFor(user: UserEntity, client: String, otpVerifiedPhone: String? = null): IssuedSession {
        users.lockAccount(user.id) ?: invalid()
        return issue(user, UUID.randomUUID(), client, OffsetDateTime.now(), otpVerifiedPhone)
    }

    private fun issue(user: UserEntity, id: UUID, client: String, startedAt: OffsetDateTime, otpVerifiedPhone: String?): IssuedSession {
        val raw = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(64).also(random::nextBytes))
        repo.save(RefreshTokenEntity(
            user = user, tokenHash = hash(raw), expiresAt = OffsetDateTime.now().plusDays(props.refreshTtlDays),
            sessionId = id, clientKind = client, sessionStartedAt = startedAt, otpVerifiedPhone = otpVerifiedPhone,
        ))
        return IssuedSession(raw, id)
    }

    @Transactional(noRollbackFor = [InvalidCredentialsException::class])
    fun rotate(raw: String, client: String): Pair<UserEntity, IssuedSession> {
        val hash = hash(raw)
        val user = repo.findOwnerId(hash)?.let(users::lockAccount) ?: invalid()
        val token = repo.findByTokenHash(hash) ?: invalid()
        val now = OffsetDateTime.now()
        if (token.revokedAt != null) {
            if (token.rotated && token.expiresAt.isAfter(now)) repo.revokeSession(user.id, token.sessionId, now)
            invalid()
        }
        if (!token.expiresAt.isAfter(now) || !user.isActive) invalid()
        token.revokedAt = now
        token.rotated = true
        repo.flush()
        val kind = if (token.clientKind == "UNKNOWN") client else token.clientKind
        return user to issue(user, token.sessionId, kind, token.sessionStartedAt, token.otpVerifiedPhone)
    }

    @Transactional(readOnly = true)
    fun isActive(userId: Long, sessionId: UUID): Boolean =
        repo.existsByUserIdAndSessionIdAndRevokedAtIsNullAndExpiresAtAfter(userId, sessionId, OffsetDateTime.now())

    @Transactional(readOnly = true)
    fun list(userId: Long, current: UUID?): List<AccountSession> =
        repo.findByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(userId, OffsetDateTime.now())
            .map {
                AccountSession(it.sessionId, it.clientKind, it.sessionStartedAt.toInstant().toString(),
                    (it.createdAt ?: it.sessionStartedAt).toInstant().toString(), it.sessionId == current)
            }
            .sortedByDescending { it.current }

    @Transactional
    fun revokeSession(userId: Long, id: UUID) {
        users.lockAccount(userId) ?: invalid()
        if (repo.revokeSession(userId, id, OffsetDateTime.now()) == 0) {
            throw NotFoundException("Session not found", "SESSION_NOT_FOUND")
        }
    }

    @Transactional
    fun revoke(raw: String) {
        val hash = hash(raw)
        val user = repo.findOwnerId(hash)?.let(users::lockAccount) ?: return
        val token = repo.findByTokenHash(hash) ?: return
        repo.revokeSession(user.id, token.sessionId, OffsetDateTime.now())
    }

    @Transactional
    fun revokeAllForUser(userId: Long) {
        users.lockAccount(userId) ?: invalid()
        repo.revokeAllActiveForUser(userId, OffsetDateTime.now())
    }

    private fun invalid(): Nothing = throw InvalidCredentialsException("Invalid refresh token")
}
