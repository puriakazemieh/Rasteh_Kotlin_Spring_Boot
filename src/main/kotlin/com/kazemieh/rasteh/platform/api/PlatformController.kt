package com.kazemieh.rasteh.platform.api

import com.kazemieh.rasteh.platform.application.NotificationPreferenceService
import com.kazemieh.rasteh.platform.application.NotificationPreferenceView
import com.kazemieh.rasteh.platform.application.PlatformService
import com.kazemieh.rasteh.platform.domain.MediaClassification
import com.kazemieh.rasteh.platform.domain.ModerationCaseStatus
import com.kazemieh.rasteh.platform.domain.ModerationQueueType
import com.kazemieh.rasteh.platform.domain.ModerationSeverity
import com.kazemieh.rasteh.platform.domain.NotificationChannel
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class CreateUploadIntentRequest(
    val originalFilename: String? = null,
    val declaredMime: String,
    val sizeBytes: Long,
    val classification: MediaClassification = MediaClassification.PRIVATE,
)

data class OpenCaseRequest(
    val queueType: ModerationQueueType,
    val targetId: String,
    val severity: ModerationSeverity,
    val auditNote: String? = null,
)

data class ResolveCaseRequest(
    val status: ModerationCaseStatus,
    val auditNote: String,
)

@RestController
@RequestMapping("/api/v1/media")
class MediaIntentController(
    private val platformService: PlatformService,
) {
    @PostMapping("/intents")
    fun createIntent(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: CreateUploadIntentRequest) =
        platformService.createUploadIntent(principal.id, body.originalFilename, body.declaredMime, body.sizeBytes, body.classification)
}

@RestController
@RequestMapping("/api/v1/notifications/preferences")
class NotificationPreferenceController(
    private val preferenceService: NotificationPreferenceService,
) {
    @GetMapping
    fun list(@AuthenticationPrincipal principal: UserPrincipal): List<NotificationPreferenceView> =
        preferenceService.listForUser(principal.id)

    @PutMapping
    fun update(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody body: NotificationPreferenceView,
    ): NotificationPreferenceView = preferenceService.setPreference(principal.id, body.channel, body.enabled)
}

@RestController
@RequestMapping("/api/admin/v1/moderation")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPERADMIN')")
class ModerationCaseAdminController(
    private val platformService: PlatformService,
) {
    @PostMapping("/cases")
    fun openCase(@RequestBody body: OpenCaseRequest) =
        platformService.openModerationCase(body.queueType, body.targetId, body.severity, body.auditNote)

    @PostMapping("/cases/{id}/resolve")
    fun resolveCase(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: UUID,
        @RequestBody body: ResolveCaseRequest,
    ) = platformService.resolveModerationCase(principal.id, id, body.status, body.auditNote)
}
