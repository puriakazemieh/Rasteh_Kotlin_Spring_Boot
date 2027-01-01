package com.kazemieh.rasteh.identity.application

import com.kazemieh.rasteh.identity.application.exception.InvalidCredentialsException
import com.kazemieh.rasteh.identity.persistence.RefreshTokenRepository
import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.identity.persistence.entity.RefreshTokenEntity
import com.kazemieh.rasteh.identity.persistence.entity.UserEntity
import com.kazemieh.rasteh.shared.security.jwt.JwtProperties
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime

class RefreshTokenServiceTest {
    private val repository = mockk<RefreshTokenRepository>(relaxed = true)
    private val users = mockk<UserRepository>()
    private val service = RefreshTokenService(
        repository,
        JwtProperties("test-secret-key-material-that-is-long-enough", "test", 15, 30),
        users,
    )

    @Test
    fun `replayed revoked refresh token revokes its own session family`() {
        val user = UserEntity(id = 7)
        val token = RefreshTokenEntity(
            user = user,
            tokenHash = "hash",
            expiresAt = OffsetDateTime.now().plusDays(1),
            revokedAt = OffsetDateTime.now().minusMinutes(1),
            rotated = true,
        )
        every { repository.findByTokenHash(any()) } returns token
        every { repository.findOwnerId(any()) } returns user.id
        every { users.lockAccount(user.id) } returns user

        assertThatThrownBy { service.rotate("replayed-token", "DESKTOP") }
            .isInstanceOf(InvalidCredentialsException::class.java)

        verify(exactly = 1) { repository.revokeSession(7, token.sessionId, any()) }
    }
}
