package com.kazemieh.rasteh.reviews.persistence

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import java.time.OffsetDateTime

@Entity
@Table(name = "verified_reviews")
class VerifiedReviewEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "user_id", nullable = false)
    var userId: Long = 0,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "shop_owner_user_id", nullable = false)
    var shopOwnerUserId: Long = 0,

    @Column(name = "offer_id")
    var offerId: Long? = null,

    @Column(name = "verification_type", nullable = false, length = 32)
    var verificationType: String = "UNVERIFIED",

    @Column(name = "reference_type", nullable = false, length = 32)
    var referenceType: String = "NONE",

    @Column(name = "reference_id")
    var referenceId: Long? = null,

    @Column(name = "price_honesty_score", nullable = false)
    var priceHonestyScore: Int = 5,

    @Column(name = "stock_accuracy_score", nullable = false)
    var stockAccuracyScore: Int = 5,

    @Column(name = "service_score", nullable = false)
    var serviceScore: Int = 5,

    @Column(name = "comment", nullable = false, columnDefinition = "TEXT")
    var comment: String = "",

    @Column(name = "merchant_reply", columnDefinition = "TEXT")
    var merchantReply: String? = null,

    @Column(name = "merchant_replied_at")
    var merchantRepliedAt: OffsetDateTime? = null,

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "public_qa_questions")
class PublicQaQuestionEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "shop_location_id", nullable = false)
    var shopLocationId: Long = 0,

    @Column(name = "offer_id")
    var offerId: Long? = null,

    @Column(name = "asker_user_id", nullable = false)
    var askerUserId: Long = 0,

    @Column(name = "question_text", nullable = false, columnDefinition = "TEXT")
    var questionText: String = "",

    @Column(name = "status", nullable = false, length = 24)
    var status: String = "PUBLISHED",

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

@Entity
@Table(name = "public_qa_answers")
class PublicQaAnswerEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "question_id", nullable = false)
    var questionId: Long = 0,

    @Column(name = "author_user_id", nullable = false)
    var authorUserId: Long = 0,

    @Column(name = "is_official_merchant", nullable = false)
    var isOfficialMerchant: Boolean = false,

    @Column(name = "answer_text", nullable = false, columnDefinition = "TEXT")
    var answerText: String = "",

    @Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
)

interface VerifiedReviewRepository : JpaRepository<VerifiedReviewEntity, Long> {
    fun findAllByShopLocationIdOrderByCreatedAtDesc(shopLocationId: Long): List<VerifiedReviewEntity>
    fun existsByUserIdAndReferenceTypeAndReferenceId(userId: Long, referenceType: String, referenceId: Long): Boolean
}

interface PublicQaQuestionRepository : JpaRepository<PublicQaQuestionEntity, Long> {
    fun findAllByShopLocationIdAndStatusOrderByCreatedAtDesc(shopLocationId: Long, status: String): List<PublicQaQuestionEntity>
}

interface PublicQaAnswerRepository : JpaRepository<PublicQaAnswerEntity, Long> {
    fun findAllByQuestionIdInOrderByCreatedAtAsc(questionIds: Collection<Long>): List<PublicQaAnswerEntity>
}
