package com.kazemieh.rasteh.marketplace.persistence

import com.kazemieh.rasteh.marketplace.domain.ShopStatus
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor

interface ShopRepository : JpaRepository<ShopEntity, Long>, JpaSpecificationExecutor<ShopEntity> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select item from ShopEntity item where item.id = :id")
    fun lockById(id: Long): ShopEntity?

    fun findAllByOwnerIdOrderByCreatedAtDesc(ownerId: Long): List<ShopEntity>
    fun findAllByStatusOrderByCreatedAtDesc(status: ShopStatus): List<ShopEntity>
    fun findAllByLocationIdAndStatusOrderByRatingDesc(locationId: Long, status: ShopStatus): List<ShopEntity>
    fun findAllByLocationIdAndRastehIdAndStatusOrderByRatingDesc(locationId: Long, rastehId: Long, status: ShopStatus): List<ShopEntity>
    fun countByOwnerId(ownerId: Long): Long
}
