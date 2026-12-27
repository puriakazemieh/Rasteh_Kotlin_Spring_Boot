package com.kazemieh.rasteh.interaction.application

import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.identity.persistence.entity.UserEntity
import com.kazemieh.rasteh.interaction.persistence.ConversationRepository
import com.kazemieh.rasteh.interaction.persistence.MessageRepository
import com.kazemieh.rasteh.interaction.persistence.entity.ConversationEntity
import com.kazemieh.rasteh.interaction.persistence.entity.MessageEntity
import com.kazemieh.rasteh.marketplace.persistence.ShopRepository
import com.kazemieh.rasteh.marketplace.persistence.entity.ShopEntity
import com.kazemieh.rasteh.shared.error.ChatAccessDeniedException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.Pageable
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Optional

class ChatServiceTest {
    private val conversationRepository = mockk<ConversationRepository>()
    private val messageRepository = mockk<MessageRepository>()
    private val shopRepository = mockk<ShopRepository>()
    private val userRepository = mockk<UserRepository>()
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-27T12:00:00Z"), ZoneOffset.UTC)

    private val service = ChatService(
        conversationRepository = conversationRepository,
        messageRepository = messageRepository,
        shopRepository = shopRepository,
        userRepository = userRepository,
        clock = fixedClock,
    )

    @Test
    fun `blocks shop owner from starting customer chat with own shop`() {
        val owner = UserEntity(id = 10L)
        val shop = ShopEntity(id = 5L, owner = owner, name = "الکتریکی نور")
        every { conversationRepository.findByCustomerIdAndShopId(10L, 5L) } returns null
        every { shopRepository.findById(5L) } returns Optional.of(shop)

        assertThatThrownBy { service.startOrGet(10L, 5L) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("own shop")
    }

    @Test
    fun `denies non-participant and clamps pagination size`() {
        val customer = UserEntity(id = 1L)
        val owner = UserEntity(id = 2L)
        val shop = ShopEntity(id = 5L, owner = owner, name = "فروشگاه")
        val conversation = ConversationEntity(id = 100L, customer = customer, shop = shop)
        every { conversationRepository.findById(100L) } returns Optional.of(conversation)
        every { messageRepository.findAllByConversationIdOrderByIdAsc(100L, any<Pageable>()) } returns PageImpl(emptyList())

        assertThatThrownBy { service.listMessages(userId = 99L, isAdmin = false, conversationId = 100L) }
            .isInstanceOf(ChatAccessDeniedException::class.java)

        service.listMessages(userId = 1L, isAdmin = false, conversationId = 100L, page = -2, size = 500)
        verify {
            messageRepository.findAllByConversationIdOrderByIdAsc(
                100L,
                match { it.pageNumber == 0 && it.pageSize == ChatService.MAX_PAGE_SIZE },
            )
        }
    }

    @Test
    fun `enforces per-user chat rate limit and message length`() {
        val customer = UserEntity(id = 1L)
        val owner = UserEntity(id = 2L)
        val shop = ShopEntity(id = 5L, owner = owner, name = "فروشگاه")
        val conversation = ConversationEntity(id = 100L, customer = customer, shop = shop)
        every { conversationRepository.findById(100L) } returns Optional.of(conversation)
        every { messageRepository.save(any<MessageEntity>()) } answers {
            val m = firstArg<MessageEntity>()
            MessageEntity(id = 1L, conversation = m.conversation, senderUserId = m.senderUserId, body = m.body)
        }

        assertThatThrownBy { service.sendMessage(1L, false, 100L, "   ") }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { service.sendMessage(1L, false, 100L, "a".repeat(ChatService.MAX_MESSAGE_LENGTH + 1)) }
            .isInstanceOf(IllegalArgumentException::class.java)

        repeat(ChatService.MAX_MESSAGES_PER_MINUTE) { idx ->
            val sent = service.sendMessage(1L, false, 100L, "پیام $idx")
            assertThat(sent.body).isEqualTo("پیام $idx")
        }

        assertThatThrownBy { service.sendMessage(1L, false, 100L, "overflow") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("rate limit")
    }
}
