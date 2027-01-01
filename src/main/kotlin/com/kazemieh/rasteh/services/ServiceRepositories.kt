package com.kazemieh.rasteh.services

import com.kazemieh.rasteh.services.entity.AppointmentEntity
import com.kazemieh.rasteh.services.entity.GiftCardEntity
import com.kazemieh.rasteh.services.entity.ReturnRequestEntity
import org.springframework.data.jpa.repository.JpaRepository

interface AppointmentRepository : JpaRepository<AppointmentEntity, Long> {
    fun findAllByUserIdOrderByIdDesc(userId: Long): List<AppointmentEntity>
    fun findAllByShopIdOrderByIdDesc(shopId: Long): List<AppointmentEntity>
}

interface GiftCardRepository : JpaRepository<GiftCardEntity, Long> {
    fun findByCode(code: String): GiftCardEntity?
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select card from GiftCardEntity card where card.code = :code")
    fun lockByCode(code: String): GiftCardEntity?

    fun findByPurchaserIdAndPurchaseKey(purchaserId: Long, purchaseKey: java.util.UUID): GiftCardEntity?
    fun findAllByOwnerUserIdOrPurchaserIdOrderByIdDesc(ownerUserId: Long, purchaserId: Long): List<GiftCardEntity>
}

interface ReturnRequestRepository : JpaRepository<ReturnRequestEntity, Long> {
    fun findAllByUserIdOrderByIdDesc(userId: Long): List<ReturnRequestEntity>
}
