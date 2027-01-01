package com.kazemieh.rasteh.payment.persistence.entity

import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.math.BigDecimal
import java.time.OffsetDateTime

@Entity
@Table(name = "payments")
class PaymentEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,

    @Column(name = "order_id", nullable = true)
    var orderId: Long? = null,

    @Column(name = "wallet_transaction_id")
    var walletTransactionId: Long? = null,

    @Column(name = "user_id")
    var userId: Long? = null,

    @Column(name = "idempotency_key", length = 100)
    var idempotencyKey: String? = null,

    @Column(name = "purpose")
    var purpose: String? = null,

    @Column(name = "target_id")
    var targetId: String? = null,

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    var amount: BigDecimal = BigDecimal.ZERO,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    var status: PaymentStatus = PaymentStatus.PENDING,

    @Column(name = "authority", nullable = false, length = 100)
    var authority: String = "",

    @Column(name = "ref_id", length = 100)
    var refId: String? = null,

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: OffsetDateTime? = null,

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime? = null,
)
