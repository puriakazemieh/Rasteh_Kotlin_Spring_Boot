package com.kazemieh.rasteh.marketplace.onboarding

import com.kazemieh.rasteh.exchange.listingPhoto
import com.kazemieh.rasteh.identity.authorization.AuthorizationService
import com.kazemieh.rasteh.identity.authorization.Capability
import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.shared.SmsService
import com.kazemieh.rasteh.shared.error.ApiException
import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.shared.error.ForbiddenException
import com.kazemieh.rasteh.shared.error.NotFoundException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.OffsetDateTime
import java.util.Base64
import java.util.HexFormat
import java.util.UUID

data class DocumentUpload(val photo: String)
data class ClaimCode(val otp: String)
data class ClaimDelivery(val status: ClaimStatus, val sent: Boolean, val retryAfterSeconds: Long)
data class ApplicationDocument(val id: UUID, val available: Boolean)
data class ApplicationProgress(val application: ShopApplicationEntity, val documents: List<ApplicationDocument>, val claimStatus: ClaimStatus?)

@Service
class ApplicationProgressService(
    private val applications: ShopApplicationRepository,
    private val evidence: ApplicationEvidenceRepository,
    private val claims: ShopClaimRepository,
    private val users: UserRepository,
    private val auth: AuthorizationService,
    private val sms: SmsService,
    private val audit: OnboardingAuditRepository,
    private val db: JdbcTemplate,
) {
    private val random = SecureRandom()

    @Transactional(readOnly = true)
    fun mine(userId: Long) = applications.findTop30ByApplicantUserIdOrderByCreatedAtDesc(userId)

    @Transactional(readOnly = true)
    fun detail(userId: Long, id: UUID): ApplicationProgress {
        val app = visible(userId, id)
        val documents = db.query("""select e.id, c.evidence_id is not null and e.retention_until > current_timestamp
            from application_evidence e left join application_evidence_content c on c.evidence_id=e.id
            where e.application_id=? order by e.created_at, e.id""",
            { row, _ -> ApplicationDocument(row.getObject(1, UUID::class.java), row.getBoolean(2)) }, id)
        return ApplicationProgress(app, documents, claims.findByApplicationId(id)?.status)
    }

    @Transactional
    fun upload(userId: Long, id: UUID, request: DocumentUpload): ApplicationDocument {
        val app = lockedOwner(userId, id)
        if (app.status !in setOf(ApplicationStatus.DRAFT, ApplicationStatus.CONSENTED, ApplicationStatus.NEEDS_CHANGES, ApplicationStatus.REJECTED)) denied()
        val jpeg = requireNotNull(listingPhoto(request.photo, 1920))
        val sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(jpeg)))
        val prior = evidence.findByApplicationIdAndSha256(id, sha)
        val document = prior ?: run {
            if (evidence.findAllByApplicationId(id).size >= 6) {
                throw BadRequestException("At most six documents can be attached", "DOCUMENT_LIMIT")
            }
            val key = UUID.randomUUID()
            evidence.saveAndFlush(ApplicationEvidenceEntity(id=key, applicationId=id,
                objectKey="private/shop-applications/$id/$key", mediaType="image/jpeg", sha256=sha, uploadedByUserId=userId))
        }
        document.retentionUntil = OffsetDateTime.now().plusDays(90)
        db.update("""insert into application_evidence_content(evidence_id, jpeg_base64) values (?,?)
            on conflict (evidence_id) do update set jpeg_base64=excluded.jpeg_base64""", document.id, jpeg)
        audit.save(OnboardingAuditEntity(applicationId=id, actorUserId=userId, action="DOCUMENT_UPLOADED"))
        return ApplicationDocument(document.id, true)
    }

    @Transactional(readOnly = true)
    fun read(userId: Long, id: UUID, documentId: UUID): ByteArray {
        visible(userId, id)
        val content = db.queryForList("""select c.jpeg_base64 from application_evidence_content c
            join application_evidence e on e.id=c.evidence_id where e.application_id=? and e.id=?
                and e.retention_until > current_timestamp""", String::class.java, id, documentId).singleOrNull()
            ?: throw NotFoundException("Document not found", "DOCUMENT_NOT_FOUND")
        return Base64.getDecoder().decode(content)
    }

    @Scheduled(cron = "0 15 3 * * *", zone = "Asia/Tehran")
    @Transactional
    fun purgeExpiredDocuments() {
        db.update("""delete from application_evidence_content where evidence_id in
            (select id from application_evidence where retention_until <= current_timestamp)""")
        db.update("delete from shop_claim_challenges where expires_at <= current_timestamp")
    }

    @Transactional
    fun sendCode(userId: Long, id: UUID): ClaimDelivery {
        val app = lockedOwner(userId, id)
        if (app.status != ApplicationStatus.CLAIM_PENDING) denied()
        val now = OffsetDateTime.now()
        val claim = claims.findByApplicationId(id) ?: claims.saveAndFlush(ShopClaimEntity(applicationId=id, claimantUserId=userId))
        if (claim.status != ClaimStatus.PENDING_OTP) return ClaimDelivery(claim.status, false, 0)
        val next = db.query("select resend_at from shop_claim_challenges where claim_id=?",
            { row, _ -> row.getObject(1, OffsetDateTime::class.java) }, claim.id).singleOrNull()
        if (next != null && next.isAfter(now)) {
            val wait = Duration.between(now, next)
            return ClaimDelivery(claim.status, false, wait.seconds + if (wait.nano > 0) 1L else 0L)
        }
        val accountPhone = users.findById(userId).orElse(null)?.phone
        val mobile = listOfNotNull(app.phone, accountPhone).map { phone ->
            phone.mapNotNull { it.digitToIntOrNull() }.joinToString("")
        }.firstOrNull { it.matches(Regex("09[0-9]{9}")) }
            ?: throw BadRequestException("A mobile number is required for the claim", "CLAIM_MOBILE_REQUIRED")
        val code = (100000 + random.nextInt(900000)).toString()
        if (!sms.sendSms(mobile, "Your shop ownership code is: $code")) {
            throw ApiException("Could not send the ownership code", "OTP_DELIVERY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE)
        }
        val sentAt = OffsetDateTime.now()
        db.update("""insert into shop_claim_challenges(claim_id, code, expires_at, resend_at, attempts)
            values (?,?,?,?,0) on conflict (claim_id) do update set code=excluded.code, expires_at=excluded.expires_at,
            resend_at=excluded.resend_at, attempts=0""", claim.id, code, sentAt.plusMinutes(5), sentAt.plusSeconds(120))
        return ClaimDelivery(claim.status, true, 120)
    }

    @Transactional(noRollbackFor = [BadRequestException::class])
    fun verify(userId: Long, id: UUID, otp: String): ShopClaimEntity {
        val app = lockedOwner(userId, id)
        if (app.status != ApplicationStatus.CLAIM_PENDING) denied()
        val claim = claims.findByApplicationId(id) ?: denied()
        if (claim.status != ClaimStatus.PENDING_OTP) denied()
        val count = db.update("""update shop_claim_challenges set attempts=attempts+1
            where claim_id=? and expires_at>current_timestamp and attempts<5""", claim.id)
        val matches = count == 1 && db.queryForList("select code from shop_claim_challenges where claim_id=? and code=?",
            String::class.java, claim.id, otp).isNotEmpty()
        if (!matches) throw BadRequestException("Incorrect or expired ownership code", "INVALID_OTP")
        db.update("delete from shop_claim_challenges where claim_id=?", claim.id)
        claim.status = ClaimStatus.VERIFIED
        claim.otpVerifiedAt = OffsetDateTime.now()
        audit.save(OnboardingAuditEntity(applicationId=id, actorUserId=userId, action="CLAIM_VERIFIED"))
        return claim
    }

    private fun visible(userId: Long, id: UUID): ShopApplicationEntity =
        applications.findById(id).orElseThrow { missing() }.also {
            if (it.applicantUserId != userId && !auth.can(userId, Capability.SHOP_APPLICATION_REVIEW)) denied()
        }

    private fun lockedOwner(userId: Long, id: UUID): ShopApplicationEntity =
        (applications.lock(id) ?: throw missing()).also { if (it.applicantUserId != userId) denied() }

    private fun missing() = NotFoundException("Application not found", "APPLICATION_NOT_FOUND")
    private fun denied(): Nothing = throw ForbiddenException("Application or claim not available", "ONBOARDING_DENIED")
}
