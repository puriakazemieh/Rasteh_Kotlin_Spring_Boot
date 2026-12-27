package com.kazemieh.rasteh.platform.application

import com.kazemieh.rasteh.catalog.application.FileStorageService
import com.kazemieh.rasteh.platform.domain.OutboxStatus
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxEntity
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxRepository
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockMultipartFile
import java.time.OffsetDateTime

class PlatformHardeningTest {
    @Test
    fun `legacy FileStorageService fails closed by default and blocks MIME spoofs when enabled`() {
        val disabled = FileStorageService(legacyLocalUploadEnabled = false)
        val fakeJpg = MockMultipartFile("file", "../../evil.jpg", "image/jpeg", "<svg></svg>".toByteArray())
        assertThatThrownBy { disabled.saveFile(fakeJpg) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("disabled")

        val enabled = FileStorageService(legacyLocalUploadEnabled = true)
        assertThatThrownBy { enabled.saveFile(fakeJpg) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("magic bytes")
    }

    @Test
    fun `outbox dispatcher transitions exhausted entries to DEAD_LETTER`() {
        val repo = mockk<NotificationOutboxRepository>()
        val failingSender = object : NotificationChannelSender {
            override fun send(entry: NotificationOutboxEntity): Boolean = false
        }
        val entry = NotificationOutboxEntity(dedupeKey = "k-1", attempts = 4, status = OutboxStatus.FAILED)
        val now = OffsetDateTime.parse("2026-12-27T12:00:00Z")

        every { repo.findAllByStatusInAndNextAttemptAtBefore(any(), now) } returns listOf(entry)
        every { repo.save(any()) } answers { firstArg() }

        val dispatcher = NotificationOutboxDispatcher(repo, failingSender)
        val sent = dispatcher.dispatchDue(now)
        assertThat(sent).isEqualTo(0)
        assertThat(entry.attempts).isEqualTo(5)
        assertThat(entry.status).isEqualTo(OutboxStatus.DEAD_LETTER)
    }
}
