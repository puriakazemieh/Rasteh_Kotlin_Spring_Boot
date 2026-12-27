package com.kazemieh.rasteh.interaction.application

import com.kazemieh.rasteh.identity.application.exception.UserNotFoundException
import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.interaction.api.dto.ConversationResponse
import com.kazemieh.rasteh.interaction.api.dto.MessageResponse
import com.kazemieh.rasteh.interaction.api.mapper.ConversationMapper
import com.kazemieh.rasteh.interaction.api.mapper.MessageMapper
import com.kazemieh.rasteh.interaction.persistence.ConversationRepository
import com.kazemieh.rasteh.interaction.persistence.MessageRepository
import com.kazemieh.rasteh.interaction.persistence.entity.ConversationEntity
import com.kazemieh.rasteh.interaction.persistence.entity.MessageEntity
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.safety.application.ChatSafetyService
import com.kazemieh.rasteh.shared.error.ChatAccessDeniedException
import com.kazemieh.rasteh.shared.error.ConversationNotFoundException
import com.kazemieh.rasteh.shared.error.ShopNotFoundException
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap

@Service
class ChatService(
    private val conversationRepository: ConversationRepository,
    private val messageRepository: MessageRepository,
    private val shopRepository: ShopRepository,
    private val userRepository: UserRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val chatSafetyService: ChatSafetyService? = null,
) {
    companion object {
        const val MAX_PAGE_SIZE = 50
        const val MAX_MESSAGE_LENGTH = 2000
        const val MAX_MESSAGES_PER_MINUTE = 20
    }

    private val sendTimestamps = ConcurrentHashMap<Long, ArrayDeque<Instant>>()

    /** خریدار گفت‌وگو با فروشگاه را می‌سازد یا برمی‌گرداند. */
    @Transactional
    fun startOrGet(userId: Long, shopId: Long): ConversationResponse {
        val existing = conversationRepository.findByCustomerIdAndShopId(userId, shopId)
        if (existing != null) return ConversationMapper.toResponse(existing)

        val shop = shopRepository.findById(shopId).orElseThrow { ShopNotFoundException(shopId) }
        require(shop.owner?.id != userId) { "Shop owners cannot start a customer conversation with their own shop" }
        val customer = userRepository.findById(userId).orElseThrow { UserNotFoundException() }
        val conversation = conversationRepository.save(
            ConversationEntity(customer = customer, shop = shop, lastMessageAt = OffsetDateTime.now(clock)),
        )
        return ConversationMapper.toResponse(conversation)
    }

    /** گفت‌وگوهای من — صفحه‌بندی‌شده با سقف امن. */
    @Transactional(readOnly = true)
    fun listMine(userId: Long, page: Int = 0, size: Int = 20): List<ConversationResponse> {
        val safePage = page.coerceAtLeast(0)
        val safeSize = size.coerceIn(1, MAX_PAGE_SIZE)
        val asCustomer = conversationRepository.findAllByCustomerIdOrderByLastMessageAtDesc(userId)
        val asVendor = conversationRepository.findAllByShopOwnerIdOrderByLastMessageAtDesc(userId)
        val combined = (asCustomer + asVendor)
            .distinctBy { it.id }
            .sortedByDescending { it.lastMessageAt }
        val from = (safePage * safeSize).coerceAtMost(combined.size)
        val to = (from + safeSize).coerceAtMost(combined.size)
        return combined.subList(from, to).map(ConversationMapper::toResponse)
    }

    @Transactional(readOnly = true)
    fun listMessages(
        userId: Long,
        isAdmin: Boolean,
        conversationId: Long,
        page: Int = 0,
        size: Int = MAX_PAGE_SIZE,
    ): List<MessageResponse> {
        requireParticipant(conversationId, userId, isAdmin)
        val safePage = page.coerceAtLeast(0)
        val safeSize = size.coerceIn(1, MAX_PAGE_SIZE)
        return messageRepository.findAllByConversationIdOrderByIdAsc(
            conversationId,
            PageRequest.of(safePage, safeSize),
        ).content.map(MessageMapper::toResponse)
    }

    @Transactional
    fun sendMessage(userId: Long, isAdmin: Boolean, conversationId: Long, body: String): MessageResponse {
        val conversation = requireParticipant(conversationId, userId, isAdmin)
        val trimmed = body.trim()
        require(trimmed.isNotEmpty()) { "Message body must not be blank" }
        require(trimmed.length <= MAX_MESSAGE_LENGTH) { "Message exceeds maximum length of $MAX_MESSAGE_LENGTH characters" }
        val otherUserId = if (conversation.customer?.id == userId) {
            conversation.shop?.owner?.id
        } else {
            conversation.customer?.id
        }
        if (otherUserId != null && !isAdmin) {
            chatSafetyService?.assertNotBlocked(userId, otherUserId)
        }
        enforceRateLimit(userId)

        val message = messageRepository.save(
            MessageEntity(conversation = conversation, senderUserId = userId, body = trimmed),
        )
        chatSafetyService?.scanAndRecordMessage(conversationId, message.id, userId, trimmed)
        conversation.lastMessageAt = OffsetDateTime.now(clock)
        conversation.lastMessagePreview = trimmed.take(200)
        return MessageMapper.toResponse(message)
    }

    private fun enforceRateLimit(userId: Long) {
        val now = Instant.now(clock)
        val cutoff = now.minusSeconds(60)
        val queue = sendTimestamps.computeIfAbsent(userId) { ArrayDeque() }
        synchronized(queue) {
            while (queue.isNotEmpty() && queue.first().isBefore(cutoff)) {
                queue.removeFirst()
            }
            if (queue.size >= MAX_MESSAGES_PER_MINUTE) {
                throw IllegalStateException("Chat rate limit exceeded; please slow down")
            }
            queue.addLast(now)
        }
    }

    private fun requireParticipant(conversationId: Long, userId: Long, isAdmin: Boolean): ConversationEntity {
        val conversation = conversationRepository.findById(conversationId)
            .orElseThrow { ConversationNotFoundException(conversationId) }
        val isCustomer = conversation.customer?.id == userId
        val isVendor = conversation.shop?.owner?.id == userId
        if (!isAdmin && !isCustomer && !isVendor) throw ChatAccessDeniedException(conversationId)
        return conversation
    }
}
