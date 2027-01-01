package com.kazemieh.rasteh.marketplace.persistence

import com.kazemieh.rasteh.marketplace.persistence.entity.ReportEntity
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.JpaRepository

interface ReportRepository : JpaRepository<ReportEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select item from ReportEntity item where item.id = :id")
    fun lockById(id: Long): ReportEntity?

    fun findAllByStatusOrderByIdDesc(status: String): List<ReportEntity>
    fun findAllByOrderByIdDesc(): List<ReportEntity>
}
