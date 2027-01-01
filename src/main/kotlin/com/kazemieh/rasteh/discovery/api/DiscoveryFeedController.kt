package com.kazemieh.rasteh.discovery.api

import com.kazemieh.rasteh.discovery.application.DiscoveryFeedService
import com.kazemieh.rasteh.discovery.application.LocalFeedItem
import com.kazemieh.rasteh.discovery.application.MarketPoint
import com.kazemieh.rasteh.discovery.application.MarketReferenceService
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class SaveSearchRequest(
    val query: String,
    val cityId: Long? = null,
    val clusterId: UUID? = null,
    val maxPriceMinorUnits: Long? = null,
    val notifyEnabled: Boolean = true,
    val minPriceMinorUnits: Long? = null,
    val categoryId: Long? = null,
    val sort: String? = null,
    val freshOnly: Boolean = false,
    val filterVersion: Int = 0,
    val condition: String? = null,
    val neighborhoodIds: List<UUID>? = null,
)

@RestController
@RequestMapping("/api/v1/saved-searches")
class SavedSearchController(
    private val discoveryFeedService: DiscoveryFeedService,
) {
    @PostMapping
    fun create(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: SaveSearchRequest) =
        discoveryFeedService.saveSearch(principal.id, body.query, body.cityId, body.clusterId, body.maxPriceMinorUnits,
            body.notifyEnabled, body.minPriceMinorUnits, body.categoryId, body.sort, body.freshOnly, body.filterVersion,
            body.condition, body.neighborhoodIds.orEmpty())

    @GetMapping
    fun list(@AuthenticationPrincipal principal: UserPrincipal) =
        discoveryFeedService.listSavedSearches(principal.id)

    @DeleteMapping("/{id}")
    fun delete(@AuthenticationPrincipal principal: UserPrincipal, @PathVariable id: UUID): ResponseEntity<Void> {
        discoveryFeedService.deleteSavedSearch(principal.id, id)
        return ResponseEntity.noContent().build()
    }
}

@RestController
@RequestMapping("/api/v1/feed")
class LocalFeedController(
    private val discoveryFeedService: DiscoveryFeedService,
    private val reference: MarketReferenceService,
) {
    @GetMapping("/local")
    fun localFeed(
        @RequestParam(required = false) cityId: Long?,
        @RequestParam(required = false) clusterId: UUID?,
        @RequestParam(required = false) neighborhoodId: UUID?,
        @RequestParam(required = false) lat: Double?,
        @RequestParam(required = false) lng: Double?,
        @RequestParam(defaultValue = "5") radiusKm: Int,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): List<LocalFeedItem> {
        val origin = MarketPoint.optional(lat, lng)
        if (origin == null && neighborhoodId == null) return discoveryFeedService.getLocalFeed(cityId, clusterId, page, size)
        return reference.localOffers(cityId, clusterId, neighborhoodId, origin, radiusKm, page, size)
    }
}
