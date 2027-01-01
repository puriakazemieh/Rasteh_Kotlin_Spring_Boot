package com.kazemieh.rasteh.interaction.persistence.entity

import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import java.time.OffsetDateTime

@Entity
@Table(name = "messages")
class MessageEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    var conversation: ConversationEntity? = null,

    @Column(name = "sender_user_id", nullable = false)
    var senderUserId: Long = 0,

    @Column(nullable = false, columnDefinition = "text")
    var body: String = "",

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: OffsetDateTime? = null,

    @Column(name = "has_photo", nullable = false)
    var hasPhoto: Boolean = false,

    @Column(name = "client_request_id")
    var clientRequestId: java.util.UUID? = null,
)
