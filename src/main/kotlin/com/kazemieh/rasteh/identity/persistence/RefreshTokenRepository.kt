package com.kazemieh.rasteh.identity.persistence

import com.kazemieh.rasteh.identity.persistence.entity.RefreshTokenEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.OffsetDateTime
import java.util.UUID

interface RefreshTokenRepository : JpaRepository<RefreshTokenEntity, Long> {
    fun findByTokenHash(tokenHash: String): RefreshTokenEntity?

    @Query("select t.user.id from RefreshTokenEntity t where t.tokenHash = :tokenHash")
    fun findOwnerId(tokenHash: String): Long?

    fun existsByUserIdAndSessionIdAndRevokedAtIsNullAndExpiresAtAfter(
        userId: Long, sessionId: UUID, now: OffsetDateTime,
    ): Boolean

    fun findByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
        userId: Long, now: OffsetDateTime,
    ): List<RefreshTokenEntity>

    @Modifying
    @Query("""update RefreshTokenEntity t set t.revokedAt = :now
        where t.user.id = :userId and t.sessionId = :sessionId and t.revokedAt is null""")
    fun revokeSession(userId: Long, sessionId: UUID, now: OffsetDateTime): Int

    @Modifying
    @Query(
        """
        update RefreshTokenEntity t
           set t.revokedAt = :now
         where t.user.id = :userId
           and t.revokedAt is null
        """
    )
    fun revokeAllActiveForUser(@Param("userId") userId: Long, @Param("now") now: OffsetDateTime): Int
}