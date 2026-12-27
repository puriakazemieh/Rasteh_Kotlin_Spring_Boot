package com.kazemieh.rasteh.platform.application

import com.kazemieh.rasteh.platform.domain.NotificationChannel
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate

class NotificationPreferenceServiceTest {
    @Test
    fun `lists all channels defaulting unset channels to enabled`() {
        val jdbc = mockk<NamedParameterJdbcTemplate>()
        every {
            jdbc.query(any<String>(), any<MapSqlParameterSource>(), any<RowMapper<Pair<NotificationChannel, Boolean>>>())
        } returns listOf(NotificationChannel.SMS to false)

        val service = NotificationPreferenceService(jdbc)
        val prefs = service.listForUser(7L)

        assertThat(prefs).hasSize(NotificationChannel.entries.size)
        assertThat(prefs.first { it.channel == NotificationChannel.SMS }.enabled).isFalse()
        assertThat(prefs.first { it.channel == NotificationChannel.IN_APP }.enabled).isTrue()
    }

    @Test
    fun `fail-closed object storage adapter rejects unconfigured production uploads`() {
        val adapter = FailClosedObjectStorageAdapter()
        assertThatThrownBy { adapter.putQuarantine("private/test", "image/jpeg", byteArrayOf(1, 2, 3)) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("not configured")
    }
}
