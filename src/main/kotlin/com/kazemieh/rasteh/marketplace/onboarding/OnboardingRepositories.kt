package com.kazemieh.rasteh.marketplace.onboarding
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID
interface ShopApplicationRepository:JpaRepository<ShopApplicationEntity,UUID>{
 @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
 @org.springframework.data.jpa.repository.Query("select a from ShopApplicationEntity a where a.id=:id")
 fun lock(id:UUID):ShopApplicationEntity?
 fun findTop30ByApplicantUserIdOrderByCreatedAtDesc(applicantUserId:Long):List<ShopApplicationEntity>
fun findByApplicantUserIdAndIdempotencyKey(userId:Long,key:String):ShopApplicationEntity?;fun findAllByStatusOrderByIdDesc(status:ApplicationStatus):List<ShopApplicationEntity>;fun findAllByNormalizedNameAndNormalizedPhoneAndUnitId(name:String,phone:String?,unitId:UUID?):List<ShopApplicationEntity>}
interface ApplicationEvidenceRepository:JpaRepository<ApplicationEvidenceEntity,UUID>{fun findAllByApplicationId(applicationId:UUID):List<ApplicationEvidenceEntity>; fun findByApplicationIdAndSha256(applicationId:UUID, sha256:String):ApplicationEvidenceEntity?}
interface ShopClaimRepository:JpaRepository<ShopClaimEntity,UUID>{fun findByApplicationId(applicationId:UUID):ShopClaimEntity?}
interface OnboardingAuditRepository:JpaRepository<OnboardingAuditEntity,UUID>
