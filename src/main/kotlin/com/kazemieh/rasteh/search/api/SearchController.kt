package com.kazemieh.rasteh.search.api

import com.kazemieh.rasteh.canonical.domain.SaleMode
import com.kazemieh.rasteh.search.application.SearchService
import com.kazemieh.rasteh.search.domain.SearchEntityType
import com.kazemieh.rasteh.search.domain.SearchRequest
import com.kazemieh.rasteh.search.domain.SearchResponse
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

data class SearchClickEventRequest(
    val query: String? = null,
    val entityId: String,
    val intent: String = "CLICK",
)

@RestController("canonicalSearchController")
@RequestMapping("/api/v1/search")
class SearchController(
    private val searchService: SearchService,
) {
    @GetMapping
    fun search(
        @RequestParam(required = false) q: String?,
        @RequestParam(defaultValue = "ALL") entityType: SearchEntityType,
        @RequestParam(required = false) cityId: Long?,
        @RequestParam(required = false) clusterId: String?,
        @RequestParam(required = false) mode: SaleMode?,
        @RequestParam(defaultValue = "false") freshOnly: Boolean,
        @RequestParam(required = false) minPriceMinorUnits: Long?,
        @RequestParam(required = false) maxPriceMinorUnits: Long?,
        @RequestParam(required = false) lat: Double?,
        @RequestParam(required = false) lng: Double?,
        @RequestParam(required = false) radiusKm: Double?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): SearchResponse = searchService.search(
        SearchRequest(
            query = q,
            entityType = entityType,
            cityId = cityId,
            clusterId = clusterId,
            mode = mode,
            freshOnly = freshOnly,
            minPriceMinorUnits = minPriceMinorUnits,
            maxPriceMinorUnits = maxPriceMinorUnits,
            lat = lat,
            lng = lng,
            radiusKm = radiusKm,
            page = page,
            size = size,
        ),
    )

    @PostMapping("/events/click")
    fun recordClick(@RequestBody body: SearchClickEventRequest): ResponseEntity<Void> {
        require(body.entityId.isNotBlank()) { "entityId must not be blank" }
        searchService.recordClick(body.query, body.entityId, body.intent)
        return ResponseEntity.accepted().build()
    }
}
