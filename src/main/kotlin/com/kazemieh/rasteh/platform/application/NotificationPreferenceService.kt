package com.kazemieh.rasteh.platform.application

import com.kazemieh.rasteh.platform.domain.NotificationChannel
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Provider-agnostic object storage contract. Production wires an S3-compatible adapter;
 * local container disk is never the source of truth.
 */
interface ObjectStorageAdapter {
    fun putQuarantine(objectKey: String, contentType: String, bytes: ByteArray)
    fun deleteObject(objectKey: String)
}

@Service
class FailClosedObjectStorageAdapter : ObjectStorageAdapter {
    override fun putQuarantine(objectKey: String, contentType: String, bytes: ByteArray) {
        check(objectKey.startsWith("private/") || objectKey.startsWith("public/")) {
            "Object key must start with private/ or public/"
        }
        error("Production object storage adapter is not configured yet")
    }

    override fun deleteObject(objectKey: String) {
        // No-op until production S3 adapter is bound
    }
}

data class NotificationPreferenceView(
    val channel: NotificationChannel,
    val enabled: Boolean,
)

@Service
class NotificationPreferenceService(
    private val jdbc: NamedParameterJdbcTemplate,
) {
    fun listForUser(userId: Long): List<NotificationPreferenceView> {
        val stored = jdbc.query(
            "SELECT channel, enabled FROM notification_preferences WHERE user_id = :userId",
            MapSqlParameterSource("userId", userId),
        ) { rs, _ ->
            NotificationChannel.valueOf(rs.getString("channel")) to rs.getBoolean("enabled")
        }.toMap()

        return NotificationChannel.entries.map { channel ->
            NotificationPreferenceView(channel = channel, enabled = stored[channel] ?: true)
        }
    }

    @Transactional
    fun setPreference(userId: Long, channel: NotificationChannel, enabled: Boolean): NotificationPreferenceView {
        jdbc.update(
            """
            INSERT INTO notification_preferences (user_id, channel, enabled, updated_at)
            VALUES (:userId, :channel, :enabled, NOW())
            ON CONFLICT (user_id, channel)
            DO UPDATE SET enabled = EXCLUDED.enabled, updated_at = NOW()
            """.trimIndent(),
            MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("channel", channel.name)
                .addValue("enabled", enabled),
        )
        return NotificationPreferenceView(channel = channel, enabled = enabled)
    }
}
