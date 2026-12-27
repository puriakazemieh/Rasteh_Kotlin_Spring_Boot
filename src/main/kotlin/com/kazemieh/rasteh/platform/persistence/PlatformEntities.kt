package com.kazemieh.rasteh.platform.persistence

import com.kazemieh.rasteh.platform.domain.MediaClassification
import com.kazemieh.rasteh.platform.domain.MediaStatus
import com.kazemieh.rasteh.platform.domain.ModerationCaseStatus
import com.kazemieh.rasteh.platform.domain.ModerationQueueType
import com.kazemieh.rasteh.platform.domain.ModerationSeverity
import com.kazemieh.rasteh.platform.domain.NotificationChannel
import com.kazemieh.rasteh.platform.domain.OutboxStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "media_upload_intents")
class MediaUploadIntentEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "owner_user_id", nullable = false) var ownerUserId: Long = 0,
    @Column(name = "object_key", nullable = false, unique = true) var objectKey: String = "",
    @Column(name = "original_filename_meta") var originalFilenameMeta: String? = null,
    @Column(name = "declared_mime", nullable = false, length = 100) var declaredMime: String = "image/jpeg",
    @Column(name = "detected_mime", length = 100) var detectedMime: String? = null,
    @Column(name = "size_bytes", nullable = false) var sizeBytes: Long = 1,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) var classification: MediaClassification = MediaClassification.PRIVATE,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) var status: MediaStatus = MediaStatus.INTENT,
    @Column(length = 64) var sha256: String? = null,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "notification_outbox")
class NotificationOutboxEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Column(name = "dedupe_key", nullable = false, unique = true, length = 160) var dedupeKey: String = "",
    @Column(name = "recipient_user_id", nullable = false) var recipientUserId: Long = 0,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) var channel: NotificationChannel = NotificationChannel.IN_APP,
    @Column(name = "template_key", nullable = false, length = 64) var templateKey: String = "",
    @Column(nullable = false) var mandatory: Boolean = false,
    @Column(name = "payload_json", columnDefinition = "jsonb") var payloadJson: String = "{}",
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var status: OutboxStatus = OutboxStatus.PENDING,
    @Column(nullable = false) var attempts: Int = 0,
    @Column(name = "next_attempt_at", nullable = false) var nextAttemptAt: OffsetDateTime = OffsetDateTime.now(),
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
)

@Entity
@Table(name = "support_moderation_cases")
class SupportModerationCaseEntity(
    @Id var id: UUID = UUID.randomUUID(),
    @Enumerated(EnumType.STRING) @Column(name = "queue_type", nullable = false, length = 24) var queueType: ModerationQueueType = ModerationQueueType.REPORT,
    @Column(name = "target_id", nullable = false, length = 120) var targetId: String = "",
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) var severity: ModerationSeverity = ModerationSeverity.MEDIUM,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) var status: ModerationCaseStatus = ModerationCaseStatus.OPEN,
    @Column(name = "assigned_admin_id") var assignedAdminId: Long? = null,
    @Column(name = "sla_due_at", nullable = false) var slaDueAt: OffsetDateTime = OffsetDateTime.now().plusHours(24),
    @Column(name = "audit_note", columnDefinition = "text") var auditNote: String? = null,
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) var createdAt: OffsetDateTime? = null,
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) var updatedAt: OffsetDateTime? = null,
)

interface MediaUploadIntentRepository : JpaRepository<MediaUploadIntentEntity, UUID>
interface NotificationOutboxRepository : JpaRepository<NotificationOutboxEntity, UUID> {
    fun findByDedupeKey(dedupeKey: String): NotificationOutboxEntity?
    fun findAllByStatusInAndNextAttemptAtBefore(statuses: List<OutboxStatus>, now: OffsetDateTime): List<NotificationOutboxEntity>
}
interface SupportModerationCaseRepository : JpaRepository<SupportModerationCaseEntity, UUID> {
    fun findAllByStatusOrderBySlaDueAtAsc(status: ModerationCaseStatus): List<SupportModerationCaseEntity>
}
