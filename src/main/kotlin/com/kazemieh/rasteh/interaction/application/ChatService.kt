package com.kazemieh.rasteh.interaction.application

import com.kazemieh.rasteh.identity.application.exception.UserNotFoundException
import com.kazemieh.rasteh.identity.authorization.AuthorizationCatalog
import com.kazemieh.rasteh.identity.membership.persistence.ShopMembershipRepository
import com.kazemieh.rasteh.identity.membership.persistence.entity.MembershipStatus
import com.kazemieh.rasteh.identity.authorization.Capability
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
import com.kazemieh.rasteh.exchange.listingPhoto
import com.kazemieh.rasteh.marketplace.persistence.ShopProductRepository
import com.kazemieh.rasteh.shared.error.BadRequestException
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID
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
    private val products: ShopProductRepository? = null,
    private val jdbc: JdbcTemplate? = null,
    private val shopMemberships: ShopMembershipRepository? = null,
) {
    companion object {
        const val MAX_PAGE_SIZE = 50
        const val MAX_MESSAGE_LENGTH = 2000
        const val MAX_MESSAGES_PER_MINUTE = 20
    }

    private val sendTimestamps = ConcurrentHashMap<Long, ArrayDeque<Instant>>()

    /** خریدار گفت‌وگو با فروشگاه را می‌سازد یا برمی‌گرداند. */
    @Transactional
    fun startOrGet(userId: Long, shopId: Long, productId: Long? = null): ConversationResponse {
        if (productId != null) {
            val product = products?.findById(productId)?.orElse(null)
            if (product == null || product.shop?.id != shopId || !product.active ||
                product.shop?.status != com.kazemieh.rasteh.marketplace.domain.ShopStatus.APPROVED) {
                throw BadRequestException("Unavailable conversation product", "INVALID_CHAT_PRODUCT")
            }
        }
        val existing = conversationRepository.findByCustomerIdAndShopId(userId, shopId)
        if (existing != null) {
            if (productId != null) existing.lastProductId = productId
            return ConversationMapper.toResponse(existing)
        }

        val shop = shopRepository.findById(shopId).orElseThrow { ShopNotFoundException(shopId) }
        require(shop.owner?.id != userId) { "Shop owners cannot start a customer conversation with their own shop" }
        val customer = userRepository.findById(userId).orElseThrow { UserNotFoundException() }
        val conversation = conversationRepository.save(
            ConversationEntity(customer = customer, shop = shop, lastMessageAt = OffsetDateTime.now(clock), lastProductId = productId),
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
        val from = (safePage.toLong() * safeSize).coerceAtMost(combined.size.toLong()).toInt()
        val to = (from + safeSize).coerceAtMost(combined.size)
        return combined.subList(from, to).map(ConversationMapper::toResponse)
    }

    @Transactional(readOnly = true)
    fun previewSafety(userId: Long, conversationId: Long, body: String): com.kazemieh.rasteh.safety.domain.ChatSafetyScanResult {
        requireParticipant(conversationId, userId, false)
        require(body.length <= MAX_MESSAGE_LENGTH)
        return com.kazemieh.rasteh.safety.domain.ChatSafetyScanner.scan(body)
    }

    @Transactional(readOnly = true)
    fun thread(userId: Long, conversationId: Long): ConversationResponse =
        ConversationMapper.toResponse(requireParticipant(conversationId, userId, false))

    @Transactional(readOnly = true)
    fun listMessages(
        userId: Long,
        isAdmin: Boolean,
        conversationId: Long,
        page: Int = 0,
        size: Int = MAX_PAGE_SIZE,
        latest: Boolean = false,
    ): List<MessageResponse> {
        requireParticipant(conversationId, userId, isAdmin)
        val safePage = page.coerceAtLeast(0)
        val safeSize = size.coerceIn(1, MAX_PAGE_SIZE)
        if (latest) return messageRepository.findAllByConversationIdOrderByIdDesc(
            conversationId, PageRequest.of(safePage, safeSize),
        ).content.asReversed().map(MessageMapper::toResponse)
        return messageRepository.findAllByConversationIdOrderByIdAsc(
            conversationId,
            PageRequest.of(safePage, safeSize),
        ).content.map(MessageMapper::toResponse)
    }

    @Transactional
    fun sendMessage(
        userId: Long, isAdmin: Boolean, conversationId: Long, body: String,
        photo: String? = null, requestId: UUID? = null,
    ): MessageResponse {
        val conversation = requireParticipant(conversationId, userId, isAdmin && photo == null, lock = requestId != null)
        if (requestId != null) {
            messageRepository.findByConversationIdAndSenderUserIdAndClientRequestId(conversationId, userId, requestId)
                ?.let { return MessageMapper.toResponse(it) }
        }
        val trimmed = body.trim()
        require(trimmed.isNotEmpty() || photo != null) { "Message must have text or a photo" }
        require(photo == null || requestId != null) { "Photo messages require a request ID" }
        require(trimmed.length <= MAX_MESSAGE_LENGTH) { "Message exceeds maximum length of $MAX_MESSAGE_LENGTH characters" }
        if (!isAdmin || photo != null) assertConversationNotBlocked(userId, conversation)
        enforceRateLimit(userId)

        val jpeg = listingPhoto(photo)
        val message = messageRepository.save(
            MessageEntity(conversation = conversation, senderUserId = userId, body = trimmed,
                hasPhoto = jpeg != null, clientRequestId = requestId),
        )
        if (jpeg != null) {
            checkNotNull(jdbc).update("insert into chat_message_photos(message_id, jpeg_base64) values (?, ?)", message.id, jpeg)
        }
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

    @Transactional(readOnly = true)
    fun photo(userId: Long, conversationId: Long, messageId: Long): Map<String, String> {
        val conversation = requireParticipant(conversationId, userId, isAdmin = false)
        assertConversationNotBlocked(userId, conversation)
        val encoded = checkNotNull(jdbc).queryForList(
            "select p.jpeg_base64 from chat_message_photos p join messages m on m.id=p.message_id where m.conversation_id=? and p.message_id=?",
            String::class.java, conversationId, messageId,
        ).singleOrNull() ?: throw com.kazemieh.rasteh.shared.error.NotFoundException("Chat photo not found", "CHAT_PHOTO_NOT_FOUND")
        return mapOf("photo" to encoded)
    }

    private fun assertConversationNotBlocked(actor: Long, conversation: ConversationEntity) {
        val customer = conversation.customer?.id ?: return
        val owner = conversation.shop?.owner?.id ?: return
        val other = if (actor == customer) owner else customer
        chatSafetyService?.assertNotBlocked(actor, other)
        if (actor != customer && actor != owner) chatSafetyService?.assertNotBlocked(owner, customer)
    }

    @Transactional(readOnly = true)
    fun shopInbox(userId: Long, shopId: Long, page: Int, size: Int): ShopInboxPage {
        val shop = shopRepository.findById(shopId).orElseThrow { ShopNotFoundException(shopId) }
        if (!canSupport(userId, shop)) throw com.kazemieh.rasteh.shared.error.ShopAccessDeniedException(shopId)
        val slice = conversationRepository.findByShopIdOrderByLastMessageAtDescIdDesc(
            shopId, PageRequest.of(page.coerceIn(0, 10000), size.coerceIn(1, MAX_PAGE_SIZE)),
        )
        return ShopInboxPage(slice.content.map(ConversationMapper::toResponse), slice.hasNext())
    }

    private fun canSupport(userId: Long, shop: com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity): Boolean =
        shop.owner?.id == userId || shopMemberships?.findAllByUserIdAndStatus(userId, MembershipStatus.ACTIVE)
            ?.any { it.shopId == shop.id && Capability.SHOP_SUPPORT in AuthorizationCatalog.shop[it.role].orEmpty() } == true

    private fun requireParticipant(conversationId: Long, userId: Long, isAdmin: Boolean, lock: Boolean = false): ConversationEntity {
        val conversation = (if (lock) conversationRepository.lockById(conversationId)
            else conversationRepository.findById(conversationId).orElse(null))
            ?: throw ConversationNotFoundException(conversationId)
        val isCustomer = conversation.customer?.id == userId
        val isVendor = conversation.shop?.let { canSupport(userId, it) } == true
        if (!isAdmin && !isCustomer && !isVendor) throw ChatAccessDeniedException(conversationId)
        return conversation
    }
}

data class ShopInboxPage(val items: List<ConversationResponse>, val hasMore: Boolean)
