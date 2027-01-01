package com.kazemieh.rasteh.interaction.api.dto

import jakarta.validation.constraints.Size
import java.util.UUID
import jakarta.validation.constraints.NotNull
import java.time.OffsetDateTime

data class StartConversationRequest(
    @field:NotNull val shopId: Long,
    val productId: Long? = null,
)

data class SendMessageRequest(
    @field:Size(max = 2000) val body: String = "",
    @field:Size(max = 5_592_408) val photo: String? = null,
    val requestId: UUID? = null,
)

data class ConversationResponse(
    val id: Long,
    val shopId: Long?,
    val shopName: String?,
    val shopEmoji: String?,
    val customerUserId: Long?,
    val customerName: String?,
    val lastMessageAt: OffsetDateTime?,
    val lastMessagePreview: String?,
    val lastProductId: Long? = null,
)

data class MessageResponse(
    val id: Long,
    val conversationId: Long?,
    val senderUserId: Long,
    val body: String,
    val createdAt: OffsetDateTime?,
    val hasPhoto: Boolean = false,
    val safetyWarning: Boolean = false,
)
