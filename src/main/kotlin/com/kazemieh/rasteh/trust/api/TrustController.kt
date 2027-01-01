package com.kazemieh.rasteh.trust.api

import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.trust.application.ActivityItem
import com.kazemieh.rasteh.trust.application.ReservationCreatedResult
import com.kazemieh.rasteh.trust.application.TrustService
import com.kazemieh.rasteh.trust.domain.ReportReason
import com.kazemieh.rasteh.trust.domain.ReportStatus
import com.kazemieh.rasteh.trust.domain.ReportTargetType
import com.kazemieh.rasteh.trust.domain.ReservationStatus
import com.kazemieh.rasteh.trust.domain.SavedTargetType
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class SaveItemRequest(val targetType: SavedTargetType, val targetId: String)
data class FollowShopRequest(val shopLocationId: UUID, val notifyPriceDrop: Boolean = true, val notifyRestock: Boolean = true)
data class CreateReservationRequest(val offerId: UUID, val quantity: Int = 1, val idempotencyKey: String, val ttlHours: Long = 24)
data class TransitionReservationRequest(val status: ReservationStatus, val merchantNote: String? = null)
data class VerifyVisitCodeRequest(val code: String)
data class CreateTrustReviewRequest(val shopLocationId: UUID, val productId: UUID? = null, val reservationId: UUID? = null, val rating: Int, val comment: String? = null)
data class ReplyReviewRequest(val reply: String)
data class SubmitReportRequest(val targetType: ReportTargetType, val targetId: String, val reason: ReportReason, val detail: String? = null)
data class ModerateReportRequest(val status: ReportStatus, val auditNote: String)
data class HighIntentEventRequest(val eventType: String, val shopLocationId: UUID? = null)

@RestController
@RequestMapping("/api/v1/trust")
class TrustController(
    private val trustService: TrustService,
) {
    @PostMapping("/saved")
    fun save(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: SaveItemRequest) =
        trustService.saveItem(principal.id, body.targetType, body.targetId)

    @DeleteMapping("/saved")
    fun unsave(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam targetType: SavedTargetType,
        @RequestParam targetId: String,
    ): ResponseEntity<Void> {
        trustService.unsaveItem(principal.id, targetType, targetId)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/saved")
    fun listSaved(@AuthenticationPrincipal principal: UserPrincipal) = trustService.listSaved(principal.id)

    @PostMapping("/follows")
    fun follow(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: FollowShopRequest) =
        trustService.followShop(principal.id, body.shopLocationId, body.notifyPriceDrop, body.notifyRestock)

    @DeleteMapping("/follows/{shopLocationId}")
    fun unfollow(@AuthenticationPrincipal principal: UserPrincipal, @PathVariable shopLocationId: UUID): ResponseEntity<Void> {
        trustService.unfollowShop(principal.id, shopLocationId)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/follows")
    fun listFollows(@AuthenticationPrincipal principal: UserPrincipal) = trustService.listFollows(principal.id)

    @PostMapping("/reservations")
    fun createReservation(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody body: CreateReservationRequest,
    ): ReservationCreatedResult = trustService.createReservation(
        userId = principal.id,
        offerId = body.offerId,
        quantity = body.quantity,
        idempotencyKey = body.idempotencyKey,
        ttlHours = body.ttlHours,
    )

    @PostMapping("/reservations/{id}/transition")
    fun transitionReservation(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: UUID,
        @RequestBody body: TransitionReservationRequest,
    ) = trustService.transitionReservation(principal.id, id, body.status, body.merchantNote)

    @PostMapping("/reservations/{id}/verify-visit")
    fun verifyVisit(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: UUID,
        @RequestBody body: VerifyVisitCodeRequest,
    ) = trustService.verifyVisitCode(principal.id, id, body.code)

    @PostMapping("/reviews")
    fun createReview(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: CreateTrustReviewRequest) =
        trustService.createReview(principal.id, body.shopLocationId, body.productId, body.reservationId, body.rating, body.comment)

    @PostMapping("/reviews/{id}/reply")
    fun replyReview(@AuthenticationPrincipal principal: UserPrincipal, @PathVariable id: UUID, @RequestBody body: ReplyReviewRequest) =
        trustService.replyToReview(principal.id, id, body.reply)

    @PostMapping("/reviews/{id}/appeal")
    fun appealReview(@AuthenticationPrincipal principal: UserPrincipal, @PathVariable id: UUID) =
        trustService.appealReview(principal.id, id)

    @PostMapping("/reports")
    fun submitReport(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: SubmitReportRequest) =
        trustService.submitReport(principal.id, body.targetType, body.targetId, body.reason, body.detail)

    @PostMapping("/events/intent")
    fun recordIntent(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: HighIntentEventRequest): ResponseEntity<Void> {
        trustService.recordHighIntentEvent(principal.id, body.shopLocationId, body.eventType)
        return ResponseEntity.accepted().build()
    }

    @GetMapping("/activity")
    fun activity(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        @RequestParam(required = false) kind: String?,
    ): List<ActivityItem> = trustService.getConsumerActivity(principal.id, page, size, kind)
}

@RestController
@RequestMapping("/api/admin/v1/trust")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPERADMIN')")
class TrustModerationAdminController(
    private val trustService: TrustService,
) {
    @PostMapping("/reports/{id}/moderate")
    fun moderate(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: UUID,
        @RequestBody body: ModerateReportRequest,
    ) = trustService.moderateReport(principal.id, id, body.status, body.auditNote)
}
