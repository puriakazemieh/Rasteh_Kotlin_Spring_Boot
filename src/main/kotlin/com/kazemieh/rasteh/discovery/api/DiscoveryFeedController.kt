package com.kazemieh.rasteh.discovery.api

import com.kazemieh.rasteh.discovery.application.DiscoveryFeedService
import com.kazemieh.rasteh.discovery.application.LocalFeedItem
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
)

@RestController
@RequestMapping("/api/v1/saved-searches")
class SavedSearchController(
    private val discoveryFeedService: DiscoveryFeedService,
) {
    @PostMapping
    fun create(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: SaveSearchRequest) =
        discoveryFeedService.saveSearch(principal.id, body.query, body.cityId, body.clusterId, body.maxPriceMinorUnits, body.notifyEnabled)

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
) {
    @GetMapping("/local")
    fun localFeed(
        @RequestParam(required = false) cityId: Long?,
        @RequestParam(required = false) clusterId: UUID?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): List<LocalFeedItem> = discoveryFeedService.getLocalFeed(cityId, clusterId, page, size)
}
