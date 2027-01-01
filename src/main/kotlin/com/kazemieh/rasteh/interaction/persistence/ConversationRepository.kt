package com.kazemieh.rasteh.interaction.persistence

import com.kazemieh.rasteh.interaction.persistence.entity.ConversationEntity
import org.springframework.data.jpa.repository.JpaRepository

interface ConversationRepository : JpaRepository<ConversationEntity, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from ConversationEntity c where c.id = :id")
    fun lockById(id: Long): ConversationEntity?

    fun findByShopIdOrderByLastMessageAtDescIdDesc(shopId: Long, page: org.springframework.data.domain.Pageable):
        org.springframework.data.domain.Slice<ConversationEntity>

    fun findByCustomerIdAndShopId(customerId: Long, shopId: Long): ConversationEntity?
    fun findAllByCustomerIdOrderByLastMessageAtDesc(customerId: Long): List<ConversationEntity>
    fun findAllByShopOwnerIdOrderByLastMessageAtDesc(ownerId: Long): List<ConversationEntity>
}
