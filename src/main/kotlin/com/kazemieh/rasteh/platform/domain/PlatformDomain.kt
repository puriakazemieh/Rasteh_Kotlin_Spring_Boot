package com.kazemieh.rasteh.platform.domain

import java.time.OffsetDateTime
import java.util.UUID

enum class MediaClassification { PUBLIC, PRIVATE }

enum class MediaStatus { INTENT, QUARANTINED, SCANNED, PUBLISHED, REJECTED, DELETED }

enum class NotificationChannel { IN_APP, SMS, PUSH, EMAIL }

enum class OutboxStatus { PENDING, SENT, FAILED, DEAD_LETTER }

enum class ModerationQueueType { SHOP, PRODUCT, REVIEW, REPORT, CHAT, MEDIA }

enum class ModerationSeverity { LOW, MEDIUM, HIGH, CRITICAL }

enum class ModerationCaseStatus { OPEN, ASSIGNED, RESOLVED, APPEALED, CLOSED }

/**
 * Enforces random object keys (never trusts original filename in paths),
 * blocks active content (SVG/HTML/JS), oversize files, and MIME spoofing via magic bytes.
 */
object MediaSecurityValidator {
    const val MAX_UPLOAD_BYTES: Long = 10L * 1024L * 1024L // 10 MiB

    private val allowedMimes: Set<String> = setOf(
        "image/jpeg",
        "image/png",
        "image/webp",
        "application/pdf",
    )

    private val blockedMimes: Set<String> = setOf(
        "text/html",
        "image/svg+xml",
        "application/javascript",
        "text/javascript",
        "application/x-sh",
    )

    fun generateObjectKey(classification: MediaClassification): String {
        val prefix = if (classification == MediaClassification.PRIVATE) "private" else "public"
        return "$prefix/${UUID.randomUUID()}"
    }

    fun sanitizeFilenameMetadata(original: String?): String? {
        if (original.isNullOrBlank()) return null
        return original
            .replace("\\", "_")
            .replace("/", "_")
            .replace("..", "_")
            .trim()
            .take(120)
    }

    fun validateIntent(declaredMime: String, sizeBytes: Long) {
        val mime = declaredMime.trim().lowercase()
        require(mime !in blockedMimes) { "Active or scriptable media types are forbidden: $mime" }
        require(mime in allowedMimes) { "Unsupported media MIME type: $mime" }
        require(sizeBytes in 1..MAX_UPLOAD_BYTES) { "File size must be between 1 and $MAX_UPLOAD_BYTES bytes" }
    }

    fun detectMimeFromMagicBytes(header: ByteArray): String? {
        if (header.size >= 3 && header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()) {
            return "image/jpeg"
        }
        if (header.size >= 8 &&
            header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
        ) {
            return "image/png"
        }
        if (header.size >= 12 &&
            header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        if (header.size >= 4 &&
            header[0] == '%'.code.toByte() && header[1] == 'P'.code.toByte() &&
            header[2] == 'D'.code.toByte() && header[3] == 'F'.code.toByte()
        ) {
            return "application/pdf"
        }
        return null
    }
}

object NotificationOutboxPolicy {
    const val MAX_ATTEMPTS = 5

    fun shouldDeliver(mandatory: Boolean, userPreferenceEnabled: Boolean): Boolean =
        mandatory || userPreferenceEnabled

    fun nextStatusOnFailure(attemptsAfterFailure: Int): OutboxStatus =
        if (attemptsAfterFailure >= MAX_ATTEMPTS) OutboxStatus.DEAD_LETTER else OutboxStatus.FAILED
}

object ModerationSlaPolicy {
    fun dueAt(severity: ModerationSeverity, now: OffsetDateTime = OffsetDateTime.now()): OffsetDateTime = when (severity) {
        ModerationSeverity.CRITICAL -> now.plusHours(2)
        ModerationSeverity.HIGH -> now.plusHours(8)
        ModerationSeverity.MEDIUM -> now.plusHours(24)
        ModerationSeverity.LOW -> now.plusHours(72)
    }
}
