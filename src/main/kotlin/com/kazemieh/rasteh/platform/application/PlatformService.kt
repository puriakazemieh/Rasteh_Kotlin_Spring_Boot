package com.kazemieh.rasteh.platform.application

import com.kazemieh.rasteh.platform.domain.MediaClassification
import com.kazemieh.rasteh.platform.domain.MediaSecurityValidator
import com.kazemieh.rasteh.platform.domain.MediaStatus
import com.kazemieh.rasteh.platform.domain.ModerationCaseStatus
import com.kazemieh.rasteh.platform.domain.ModerationQueueType
import com.kazemieh.rasteh.platform.domain.ModerationSeverity
import com.kazemieh.rasteh.platform.domain.ModerationSlaPolicy
import com.kazemieh.rasteh.platform.domain.NotificationChannel
import com.kazemieh.rasteh.platform.domain.NotificationOutboxPolicy
import com.kazemieh.rasteh.platform.domain.OutboxStatus
import com.kazemieh.rasteh.platform.persistence.MediaUploadIntentEntity
import com.kazemieh.rasteh.platform.persistence.MediaUploadIntentRepository
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxEntity
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxRepository
import com.kazemieh.rasteh.platform.persistence.SupportModerationCaseEntity
import com.kazemieh.rasteh.platform.persistence.SupportModerationCaseRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class PlatformService(
    private val mediaRepository: MediaUploadIntentRepository,
    private val outboxRepository: NotificationOutboxRepository,
    private val caseRepository: SupportModerationCaseRepository,
) {
    @Transactional
    fun createUploadIntent(
        ownerUserId: Long,
        originalFilename: String?,
        declaredMime: String,
        sizeBytes: Long,
        classification: MediaClassification = MediaClassification.PRIVATE,
    ): MediaUploadIntentEntity {
        MediaSecurityValidator.validateIntent(declaredMime, sizeBytes)
        return mediaRepository.save(
            MediaUploadIntentEntity(
                ownerUserId = ownerUserId,
                objectKey = MediaSecurityValidator.generateObjectKey(classification),
                originalFilenameMeta = MediaSecurityValidator.sanitizeFilenameMetadata(originalFilename),
                declaredMime = declaredMime.trim().lowercase(),
                sizeBytes = sizeBytes,
                classification = classification,
                status = MediaStatus.INTENT,
            ),
        )
    }

    @Transactional
    fun quarantineAndVerifyMagicBytes(
        ownerUserId: Long,
        intentId: UUID,
        headerBytes: ByteArray,
        sha256: String?,
    ): MediaUploadIntentEntity {
        val intent = mediaRepository.findById(intentId).orElseThrow { NoSuchElementException("Upload intent not found") }
        if (intent.ownerUserId != ownerUserId) throw SecurityException("Not authorized to access this upload intent")
        val detected = MediaSecurityValidator.detectMimeFromMagicBytes(headerBytes)
        intent.detectedMime = detected
        intent.sha256 = sha256?.take(64)
        intent.status = if (detected != null && detected == intent.declaredMime) {
            MediaStatus.SCANNED
        } else {
            MediaStatus.REJECTED
        }
        return mediaRepository.save(intent)
    }

    @Transactional
    fun enqueueNotification(
        dedupeKey: String,
        recipientUserId: Long,
        channel: NotificationChannel,
        templateKey: String,
        mandatory: Boolean,
        userPreferenceEnabled: Boolean = true,
        payloadJson: String = "{}",
    ): NotificationOutboxEntity? {
        val cleanKey = dedupeKey.trim()
        require(cleanKey.isNotEmpty()) { "dedupeKey must not be blank" }
        if (!NotificationOutboxPolicy.shouldDeliver(mandatory, userPreferenceEnabled)) return null
        outboxRepository.findByDedupeKey(cleanKey)?.let { return it }
        return outboxRepository.save(
            NotificationOutboxEntity(
                dedupeKey = cleanKey.take(160),
                recipientUserId = recipientUserId,
                channel = channel,
                templateKey = templateKey.trim().take(64),
                mandatory = mandatory,
                payloadJson = payloadJson.ifBlank { "{}" },
                status = OutboxStatus.PENDING,
            ),
        )
    }

    @Transactional
    fun openModerationCase(
        queueType: ModerationQueueType,
        targetId: String,
        severity: ModerationSeverity,
        auditNote: String? = null,
    ): SupportModerationCaseEntity {
        val cleanTarget = targetId.trim()
        require(cleanTarget.isNotEmpty()) { "targetId must not be blank" }
        return caseRepository.save(
            SupportModerationCaseEntity(
                queueType = queueType,
                targetId = cleanTarget.take(120),
                severity = severity,
                status = ModerationCaseStatus.OPEN,
                slaDueAt = ModerationSlaPolicy.dueAt(severity),
                auditNote = auditNote?.take(1000),
            ),
        )
    }

    @Transactional
    fun resolveModerationCase(
        adminUserId: Long,
        caseId: UUID,
        status: ModerationCaseStatus,
        auditNote: String,
    ): SupportModerationCaseEntity {
        require(auditNote.isNotBlank()) { "auditNote is required" }
        val caseEntity = caseRepository.findById(caseId).orElseThrow { NoSuchElementException("Moderation case not found") }
        caseEntity.status = status
        caseEntity.assignedAdminId = adminUserId
        caseEntity.auditNote = auditNote.trim().take(1000)
        return caseRepository.save(caseEntity)
    }
}
