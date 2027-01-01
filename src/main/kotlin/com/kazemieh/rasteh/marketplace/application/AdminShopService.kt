package com.kazemieh.rasteh.marketplace.application

import com.kazemieh.rasteh.identity.domain.UserRole
import com.kazemieh.rasteh.marketplace.api.dto.ReviewShopRequest
import com.kazemieh.rasteh.marketplace.api.dto.ShopResponse
import com.kazemieh.rasteh.marketplace.api.mapper.ShopMapper
import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.shared.error.ConflictException
import com.kazemieh.rasteh.shared.error.ShopNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@Service
class AdminShopService(private val shopRepository: ShopRepository) {
    @Transactional(readOnly = true)
    fun listByStatus(status: ShopStatus) =
        shopRepository.findAllByStatusOrderByCreatedAtDesc(status).map(ShopMapper::toAdminResponse)

    @Transactional
    fun review(shopId: Long, actor: Long, status: ShopStatus, request: ReviewShopRequest): ShopResponse {
        val shop = shopRepository.lockById(shopId) ?: throw ShopNotFoundException(shopId)
        val reason = request.reason?.trim()
        if (status == ShopStatus.REJECTED && (reason == null || reason.length !in 1..2000)) {
            throw BadRequestException("A rejection reason of up to 2000 characters is required", "SHOP_REJECTION_REASON_REQUIRED")
        }
        if (request.expectedRevision != null && request.expectedRevision != shop.reviewRevision) {
            if (request.expectedRevision == shop.reviewRevision - 1 && shop.reviewedByUserId == actor &&
                shop.status == status && (status != ShopStatus.REJECTED || shop.rejectionReason == reason)
            ) return ShopMapper.toAdminResponse(shop)
            throw ConflictException("Shop review changed", "SHOP_REVIEW_CHANGED")
        }
        val reviewedAt = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS)
        shop.status = status
        if (status == ShopStatus.APPROVED) {
            shop.approvedAt = reviewedAt
            shop.owner?.let { if (it.role == UserRole.CUSTOMER) it.role = UserRole.VENDOR }
        }
        if (status == ShopStatus.REJECTED) shop.rejectionReason = reason
        shop.reviewedByUserId = actor
        shop.reviewedAt = reviewedAt
        shop.reviewRevision++
        return ShopMapper.toAdminResponse(shop)
    }
}
