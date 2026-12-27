package com.kazemieh.rasteh.platform.application

import com.kazemieh.rasteh.platform.domain.NotificationOutboxPolicy
import com.kazemieh.rasteh.platform.domain.OutboxStatus
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxEntity
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime

/** Pluggable channel transport; production adapters replace the safe no-op default. */
interface NotificationChannelSender {
    fun send(entry: NotificationOutboxEntity): Boolean
}

@Component
class DefaultNoOpNotificationSender : NotificationChannelSender {
    override fun send(entry: NotificationOutboxEntity): Boolean = true
}

/**
 * Polls pending/failed outbox entries, retries with exponential backoff,
 * and moves exhausted items to DEAD_LETTER without duplicating user-visible deliveries.
 */
@Component
@ConditionalOnProperty(name = ["app.platform.outbox-dispatcher-enabled"], havingValue = "true", matchIfMissing = true)
class NotificationOutboxDispatcher(
    private val outboxRepository: NotificationOutboxRepository,
    private val sender: NotificationChannelSender,
) {
    private val log = LoggerFactory.getLogger(NotificationOutboxDispatcher::class.java)

    @Scheduled(fixedDelayString = "\${app.platform.outbox-poll-ms:30000}")
    @Transactional
    fun dispatchDueScheduled() {
        dispatchDue(OffsetDateTime.now())
    }

    @Transactional
    fun dispatchDue(now: OffsetDateTime = OffsetDateTime.now()): Int {
        val due = outboxRepository.findAllByStatusInAndNextAttemptAtBefore(
            listOf(OutboxStatus.PENDING, OutboxStatus.FAILED),
            now,
        )
        var sentCount = 0
        due.forEach { entry ->
            val ok = runCatching { sender.send(entry) }.getOrDefault(false)
            entry.attempts += 1
            if (ok) {
                entry.status = OutboxStatus.SENT
                sentCount++
            } else {
                entry.status = NotificationOutboxPolicy.nextStatusOnFailure(entry.attempts)
                val backoffMinutes = (1L shl entry.attempts.coerceAtMost(6))
                entry.nextAttemptAt = now.plusMinutes(backoffMinutes)
                log.warn("Outbox notification {} failed (attempt {}, status {})", entry.id, entry.attempts, entry.status)
            }
            outboxRepository.save(entry)
        }
        return sentCount
    }
}
