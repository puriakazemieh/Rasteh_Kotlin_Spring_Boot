package com.kazemieh.rasteh.identity.persistence

import com.kazemieh.rasteh.identity.domain.UserRole
import com.kazemieh.rasteh.identity.persistence.entity.UserEntity
import org.springframework.data.jpa.repository.JpaRepository
import java.util.*

interface UserRepository : JpaRepository<UserEntity, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from UserEntity u where u.id = :id")
    fun lockAccount(id: Long): UserEntity?


    fun countByRole(role: UserRole): Long
    fun findByEmail(email: String): UserEntity?
    fun findByPhone(phone: String): UserEntity?

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from UserEntity u where u.phone = :phone")
    fun lockByPhone(phone: String): UserEntity?
    fun findByEmailOrPhone(email: String, phone: String): UserEntity?
    fun existsByEmail(email: String): Boolean
    fun existsByPhone(phone: String): Boolean
    fun findByResetPasswordToken(token: String): Optional<UserEntity>
}
