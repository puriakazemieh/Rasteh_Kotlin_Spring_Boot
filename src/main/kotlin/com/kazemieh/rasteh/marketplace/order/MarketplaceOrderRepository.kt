package com.kazemieh.rasteh.marketplace.order

import com.kazemieh.rasteh.marketplace.order.entity.MarketplaceOrderEntity
import org.springframework.data.jpa.repository.JpaRepository

interface MarketplaceOrderRepository : JpaRepository<MarketplaceOrderEntity, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select o from MarketplaceOrderEntity o where o.id=:id")
    fun lockOrder(@org.springframework.data.repository.query.Param("id") id: Long): java.util.Optional<MarketplaceOrderEntity>

    fun findAllByCustomerIdOrderByIdDesc(customerId: Long): List<MarketplaceOrderEntity>
    fun findAllByShopIdOrderByIdDesc(shopId: Long): List<MarketplaceOrderEntity>
}
