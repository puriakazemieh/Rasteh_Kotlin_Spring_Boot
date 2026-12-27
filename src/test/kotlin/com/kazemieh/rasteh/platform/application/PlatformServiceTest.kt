package com.kazemieh.rasteh.platform.application

import com.kazemieh.rasteh.platform.domain.MediaClassification
import com.kazemieh.rasteh.platform.domain.MediaStatus
import com.kazemieh.rasteh.platform.domain.NotificationChannel
import com.kazemieh.rasteh.platform.persistence.MediaUploadIntentEntity
import com.kazemieh.rasteh.platform.persistence.MediaUploadIntentRepository
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxEntity
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxRepository
import com.kazemieh.rasteh.platform.persistence.SupportModerationCaseRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.UUID

class PlatformServiceTest {
    private val mediaRepository = mockk<MediaUploadIntentRepository>()
    private val outboxRepository = mockk<NotificationOutboxRepository>()
    private val caseRepository = mockk<SupportModerationCaseRepository>()
    private val service = PlatformService(mediaRepository, outboxRepository, caseRepository)

    @Test
    fun `rejects MIME spoof during quarantine verification`() {
        val intentId = UUID.randomUUID()
        val intent = MediaUploadIntentEntity(
            id = intentId,
            ownerUserId = 10L,
            declaredMime = "image/jpeg",
            classification = MediaClassification.PRIVATE,
            status = MediaStatus.INTENT,
        )
        every { mediaRepository.findById(intentId) } returns Optional.of(intent)
        every { mediaRepository.save(any()) } answers { firstArg() }

        val result = service.quarantineAndVerifyMagicBytes(10L, intentId, "<svg></svg>".toByteArray(), "abc")
        assertThat(result.status).isEqualTo(MediaStatus.REJECTED)
        assertThat(result.detectedMime).isNull()
    }

    @Test
    fun `outbox deduplicates duplicate keys and honors opt-out for non-mandatory notifications`() {
        every { outboxRepository.findByDedupeKey("notif-1") } returns NotificationOutboxEntity(dedupeKey = "notif-1")

        val skipped = service.enqueueNotification("notif-2", 5L, NotificationChannel.SMS, "PROMO", mandatory = false, userPreferenceEnabled = false)
        assertThat(skipped).isNull()

        val existing = service.enqueueNotification("notif-1", 5L, NotificationChannel.SMS, "ORDER_PAID", mandatory = true, userPreferenceEnabled = false)
        assertThat(existing).isNotNull()
        verify(exactly = 0) { outboxRepository.save(any()) }
    }
}
