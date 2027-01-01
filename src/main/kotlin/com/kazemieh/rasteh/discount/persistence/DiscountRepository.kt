package com.kazemieh.rasteh.discount.persistence

import com.kazemieh.rasteh.discount.persistence.entity.DiscountEntity
import org.springframework.data.jpa.repository.JpaRepository
import java.util.Optional

interface DiscountRepository : JpaRepository<DiscountEntity, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select d from DiscountEntity d where d.id = :id")
    fun lockForCheckout(id: Long): DiscountEntity?

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("""update DiscountEntity d set d.usageCount = d.usageCount + 1
        where d.id = :id and d.isActive = true and (d.usageLimit is null or d.usageCount < d.usageLimit)""")
    fun consumeForCheckout(id: Long): Int

    @org.springframework.data.jpa.repository.Query(
        "select exists(select 1 from discount_claims where discount_id = :discountId and user_id = :userId)",
        nativeQuery = true,
    )
    fun claimed(discountId: Long, userId: Long): Boolean

    fun findByCode(code: String): Optional<DiscountEntity>
}
