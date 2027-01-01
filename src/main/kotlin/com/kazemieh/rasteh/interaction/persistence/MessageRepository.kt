package com.kazemieh.rasteh.interaction.persistence

import com.kazemieh.rasteh.interaction.persistence.entity.MessageEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository

interface MessageRepository : JpaRepository<MessageEntity, Long> {
    fun findByConversationIdAndSenderUserIdAndClientRequestId(
        conversationId: Long, senderUserId: Long, clientRequestId: java.util.UUID,
    ): MessageEntity?
    fun findAllByConversationIdOrderByIdDesc(conversationId: Long, pageable: Pageable): Page<MessageEntity>
    fun findAllByConversationIdOrderByIdAsc(conversationId: Long): List<MessageEntity>
    fun findAllByConversationIdOrderByIdAsc(conversationId: Long, pageable: Pageable): Page<MessageEntity>
}
