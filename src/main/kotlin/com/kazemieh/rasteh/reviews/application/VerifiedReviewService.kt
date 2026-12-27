package com.kazemieh.rasteh.reviews.application

import com.kazemieh.rasteh.reviews.domain.*
import com.kazemieh.rasteh.reviews.persistence.*
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

data class ShopReviewsOverview(
    val shopLocationId: Long,
    val summary: ReviewSummaryMetrics,
    val reviews: List<VerifiedReviewEntity>,
)

data class PublicQaThread(
    val question: PublicQaQuestionEntity,
    val answers: List<PublicQaAnswerEntity>,
)

@Service
class VerifiedReviewService(
    private val reviewRepository: VerifiedReviewRepository,
    private val questionRepository: PublicQaQuestionRepository,
    private val answerRepository: PublicQaAnswerRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Transactional
    fun submitReview(
        userId: Long,
        shopLocationId: Long,
        shopOwnerUserId: Long,
        offerId: Long?,
        verificationType: ReviewVerificationType,
        referenceType: String,
        referenceId: Long?,
        priceHonestyScore: Int,
        stockAccuracyScore: Int,
        serviceScore: Int,
        comment: String,
    ): VerifiedReviewEntity {
        require(userId != shopOwnerUserId) { "Shop owners cannot review their own shop" }
        VerifiedReviewCalculator.validateScores(priceHonestyScore, stockAccuracyScore, serviceScore)

        if (referenceId != null) {
            val dup = reviewRepository.existsByUserIdAndReferenceTypeAndReferenceId(userId, referenceType, referenceId)
            require(!dup) { "A review has already been submitted for this reference" }
        } else {
            require(verificationType == ReviewVerificationType.UNVERIFIED) {
                "Verified reviews require a valid transaction or visit referenceId"
            }
        }

        return reviewRepository.save(
            VerifiedReviewEntity(
                userId = userId,
                shopLocationId = shopLocationId,
                shopOwnerUserId = shopOwnerUserId,
                offerId = offerId,
                verificationType = verificationType.name,
                referenceType = referenceType.ifBlank { "NONE" },
                referenceId = referenceId,
                priceHonestyScore = priceHonestyScore,
                stockAccuracyScore = stockAccuracyScore,
                serviceScore = serviceScore,
                comment = comment.trim(),
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional
    fun replyAsMerchant(reviewId: Long, merchantUserId: Long, replyText: String): VerifiedReviewEntity {
        require(replyText.isNotBlank()) { "Merchant reply must not be blank" }
        val review = reviewRepository.findById(reviewId)
            .orElseThrow { NoSuchElementException("Review $reviewId not found") }
        require(review.shopOwnerUserId == merchantUserId) { "Only the shop owner can post an official reply" }
        review.merchantReply = replyText.trim()
        review.merchantRepliedAt = OffsetDateTime.now(clock)
        return reviewRepository.save(review)
    }

    @Transactional(readOnly = true)
    fun getShopReviews(shopLocationId: Long): ShopReviewsOverview {
        val list = reviewRepository.findAllByShopLocationIdOrderByCreatedAtDesc(shopLocationId)
        val inputs = list.map {
            ReviewScoreInput(
                verificationType = ReviewVerificationType.valueOf(it.verificationType),
                priceHonestyScore = it.priceHonestyScore,
                stockAccuracyScore = it.stockAccuracyScore,
                serviceScore = it.serviceScore,
            )
        }
        return ShopReviewsOverview(
            shopLocationId = shopLocationId,
            summary = VerifiedReviewCalculator.summarize(inputs),
            reviews = list,
        )
    }

    @Transactional
    fun askQuestion(
        askerUserId: Long,
        shopLocationId: Long,
        offerId: Long?,
        questionText: String,
    ): PublicQaQuestionEntity {
        val clean = questionText.trim()
        require(clean.length in 5..1000) { "Question length must be 5..1000 characters" }
        return questionRepository.save(
            PublicQaQuestionEntity(
                shopLocationId = shopLocationId,
                offerId = offerId,
                askerUserId = askerUserId,
                questionText = clean,
                status = "PUBLISHED",
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional
    fun postAnswer(
        questionId: Long,
        authorUserId: Long,
        isOfficialMerchant: Boolean,
        answerText: String,
    ): PublicQaAnswerEntity {
        require(questionRepository.existsById(questionId)) { "Question $questionId not found" }
        val clean = answerText.trim()
        require(clean.isNotEmpty()) { "Answer must not be blank" }
        return answerRepository.save(
            PublicQaAnswerEntity(
                questionId = questionId,
                authorUserId = authorUserId,
                isOfficialMerchant = isOfficialMerchant,
                answerText = clean,
                createdAt = OffsetDateTime.now(clock),
            ),
        )
    }

    @Transactional(readOnly = true)
    fun listShopQa(shopLocationId: Long): List<PublicQaThread> {
        val questions = questionRepository.findAllByShopLocationIdAndStatusOrderByCreatedAtDesc(shopLocationId, "PUBLISHED")
        if (questions.isEmpty()) return emptyList()
        val ids = questions.mapNotNull { it.id }
        val answersByQ = answerRepository.findAllByQuestionIdInOrderByCreatedAtAsc(ids).groupBy { it.questionId }
        return questions.map { q -> PublicQaThread(q, answersByQ[q.id].orEmpty()) }
    }
}
