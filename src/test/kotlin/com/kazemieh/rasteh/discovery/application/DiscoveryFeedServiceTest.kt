package com.kazemieh.rasteh.discovery.application

import com.kazemieh.rasteh.discovery.domain.SavedSearchPolicy
import com.kazemieh.rasteh.discovery.persistence.SavedSearchEntity
import com.kazemieh.rasteh.discovery.persistence.SavedSearchRepository
import com.kazemieh.rasteh.platform.application.PlatformService
import com.kazemieh.rasteh.platform.domain.NotificationChannel
import com.kazemieh.rasteh.platform.persistence.NotificationOutboxEntity
import com.kazemieh.rasteh.search.persistence.SearchQueryRepository
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class DiscoveryFeedServiceTest {
    private val savedSearchRepository = mockk<SavedSearchRepository>()
    private val searchQueryRepository = mockk<SearchQueryRepository>()
    private val platformService = mockk<PlatformService>()
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-27T12:00:00Z"), ZoneOffset.UTC)

    private val service = DiscoveryFeedService(savedSearchRepository, searchQueryRepository, platformService, fixedClock)

    @Test
    fun `enforces max saved searches per user`() {
        every { savedSearchRepository.countByUserId(7L) } returns SavedSearchPolicy.MAX_SAVED_SEARCHES_PER_USER.toLong()
        assertThatThrownBy { service.saveSearch(7L, "کابل", 1L, null, null) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Maximum saved searches")
    }

    @Test
    fun `enqueues daily digest notification on matching fresh offer`() {
        val savedId = UUID.randomUUID()
        val offerId = UUID.randomUUID()
        val saved = SavedSearchEntity(id = savedId, userId = 7L, queryNormalized = "کابل افشان", maxPriceMinorUnits = 300_000L)

        every { savedSearchRepository.findAllByNotifyEnabledTrue() } returns listOf(saved)
        every {
            platformService.enqueueNotification(
                dedupeKey = "saved-search-digest:7:$savedId:2026-12-27",
                recipientUserId = 7L,
                channel = NotificationChannel.IN_APP,
                templateKey = "SAVED_SEARCH_MATCH",
                mandatory = false,
                userPreferenceEnabled = true,
                payloadJson = any(),
            )
        } returns NotificationOutboxEntity(dedupeKey = "saved-search-digest:7:$savedId:2026-12-27")
        every { savedSearchRepository.save(any()) } answers { firstArg() }

        val count = service.notifyMatchingSavedSearches(offerId, "كابلِ افشان ۲.۵", 250_000L, stale = false)
        assertThat(count).isEqualTo(1)
        assertThat(saved.lastNotifiedAt).isNotNull()
    }
}
