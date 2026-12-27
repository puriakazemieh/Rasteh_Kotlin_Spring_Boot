package com.kazemieh.rasteh.reviews.api

import com.kazemieh.rasteh.reviews.application.PublicQaThread
import com.kazemieh.rasteh.reviews.application.ShopReviewsOverview
import com.kazemieh.rasteh.reviews.application.VerifiedReviewService
import com.kazemieh.rasteh.reviews.domain.ReviewVerificationType
import com.kazemieh.rasteh.reviews.persistence.PublicQaAnswerEntity
import com.kazemieh.rasteh.reviews.persistence.PublicQaQuestionEntity
import com.kazemieh.rasteh.reviews.persistence.VerifiedReviewEntity
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*

data class SubmitVerifiedReviewRequest(
    val shopOwnerUserId: Long,
    val offerId: Long? = null,
    val verificationType: ReviewVerificationType = ReviewVerificationType.UNVERIFIED,
    val referenceType: String = "NONE",
    val referenceId: Long? = null,
    val priceHonestyScore: Int,
    val stockAccuracyScore: Int,
    val serviceScore: Int,
    val comment: String = "",
)

data class MerchantReplyRequest(val replyText: String)
data class AskQaRequest(val offerId: Long? = null, val questionText: String)
data class PostQaAnswerRequest(val isOfficialMerchant: Boolean = false, val answerText: String)

@RestController
@RequestMapping("/api/v1")
class VerifiedReviewController(
    private val service: VerifiedReviewService,
) {
    @GetMapping("/shops/{shopLocationId}/verified-reviews")
    fun getShopReviews(@PathVariable shopLocationId: Long): ShopReviewsOverview =
        service.getShopReviews(shopLocationId)

    @PostMapping("/shops/{shopLocationId}/verified-reviews")
    fun submitReview(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: SubmitVerifiedReviewRequest,
    ): VerifiedReviewEntity =
        service.submitReview(
            userId = principal.id,
            shopLocationId = shopLocationId,
            shopOwnerUserId = req.shopOwnerUserId,
            offerId = req.offerId,
            verificationType = req.verificationType,
            referenceType = req.referenceType,
            referenceId = req.referenceId,
            priceHonestyScore = req.priceHonestyScore,
            stockAccuracyScore = req.stockAccuracyScore,
            serviceScore = req.serviceScore,
            comment = req.comment,
        )

    @PostMapping("/verified-reviews/{reviewId}/reply")
    fun replyAsMerchant(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable reviewId: Long,
        @RequestBody req: MerchantReplyRequest,
    ): VerifiedReviewEntity =
        service.replyAsMerchant(reviewId, principal.id, req.replyText)

    @GetMapping("/shops/{shopLocationId}/qa")
    fun listQa(@PathVariable shopLocationId: Long): List<PublicQaThread> =
        service.listShopQa(shopLocationId)

    @PostMapping("/shops/{shopLocationId}/qa")
    fun askQuestion(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable shopLocationId: Long,
        @RequestBody req: AskQaRequest,
    ): PublicQaQuestionEntity =
        service.askQuestion(principal.id, shopLocationId, req.offerId, req.questionText)

    @PostMapping("/qa/{questionId}/answers")
    fun postAnswer(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable questionId: Long,
        @RequestBody req: PostQaAnswerRequest,
    ): PublicQaAnswerEntity =
        service.postAnswer(questionId, principal.id, req.isOfficialMerchant, req.answerText)
}
