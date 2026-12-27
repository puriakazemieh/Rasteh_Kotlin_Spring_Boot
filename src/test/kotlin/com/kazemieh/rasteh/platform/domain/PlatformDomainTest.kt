package com.kazemieh.rasteh.platform.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime

class PlatformDomainTest {
    @Test
    fun `generates safe random object keys and sanitizes traversal metadata`() {
        val key = MediaSecurityValidator.generateObjectKey(MediaClassification.PRIVATE)
        assertThat(key).startsWith("private/")
        assertThat(key).doesNotContain("..")
        assertThat(MediaSecurityValidator.sanitizeFilenameMetadata("../../evil.svg")).doesNotContain("..").doesNotContain("/")
    }

    @Test
    fun `blocks active content svg html and oversize files`() {
        assertThatThrownBy { MediaSecurityValidator.validateIntent("image/svg+xml", 1024) }
            .hasMessageContaining("forbidden")
        assertThatThrownBy { MediaSecurityValidator.validateIntent("text/html", 1024) }
            .hasMessageContaining("forbidden")
        assertThatThrownBy { MediaSecurityValidator.validateIntent("image/jpeg", MediaSecurityValidator.MAX_UPLOAD_BYTES + 1) }
            .hasMessageContaining("size")
    }

    @Test
    fun `sniffs magic bytes accurately for jpeg png webp and pdf`() {
        assertThat(MediaSecurityValidator.detectMimeFromMagicBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
            .isEqualTo("image/jpeg")
        assertThat(MediaSecurityValidator.detectMimeFromMagicBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
            .isEqualTo("image/png")
        assertThat(MediaSecurityValidator.detectMimeFromMagicBytes("%PDF-1.7".toByteArray()))
            .isEqualTo("application/pdf")
        assertThat(MediaSecurityValidator.detectMimeFromMagicBytes("<svg>".toByteArray())).isNull()
    }

    @Test
    fun `enforces mandatory notifications dead-letter cutoff and moderation SLA`() {
        assertThat(NotificationOutboxPolicy.shouldDeliver(mandatory = true, userPreferenceEnabled = false)).isTrue()
        assertThat(NotificationOutboxPolicy.shouldDeliver(mandatory = false, userPreferenceEnabled = false)).isFalse()
        assertThat(NotificationOutboxPolicy.nextStatusOnFailure(4)).isEqualTo(OutboxStatus.FAILED)
        assertThat(NotificationOutboxPolicy.nextStatusOnFailure(5)).isEqualTo(OutboxStatus.DEAD_LETTER)

        val now = OffsetDateTime.parse("2026-12-27T12:00:00Z")
        assertThat(ModerationSlaPolicy.dueAt(ModerationSeverity.CRITICAL, now)).isEqualTo(now.plusHours(2))
        assertThat(ModerationSlaPolicy.dueAt(ModerationSeverity.LOW, now)).isEqualTo(now.plusHours(72))
    }
}
