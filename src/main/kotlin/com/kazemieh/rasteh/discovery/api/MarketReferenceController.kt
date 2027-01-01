package com.kazemieh.rasteh.discovery.api

import com.kazemieh.rasteh.discovery.application.MarketReferenceService
import com.kazemieh.rasteh.discovery.application.MarketRouteStep
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/v1/market-reference")
class MarketReferenceController(private val reference: MarketReferenceService) {
    @GetMapping("/neighborhoods")
    fun neighborhoods(
        @RequestParam(required = false) cityId: Long?,
        @RequestParam(defaultValue = "") query: String,
        @RequestParam(defaultValue = "0") offset: Int,
        @RequestParam(defaultValue = "30") size: Int,
    ) = reference.neighborhoods(cityId, query, offset, size)

    @GetMapping("/locations/{locationId}/shops/{shopId}/route")
    fun route(@PathVariable locationId: Long, @PathVariable shopId: Long) = reference.route(locationId, shopId)
}

data class NewNeighborhood(val cityId: Long, val name: String)
data class PublishedMarketRoute(val steps: List<MarketRouteStep>)

@RestController
@RequestMapping("/api/admin/market-reference")
class MarketReferenceAdminController(private val reference: MarketReferenceService) {
    @PostMapping("/neighborhoods")
    fun neighborhood(@RequestBody body: NewNeighborhood) = reference.addNeighborhood(body.cityId, body.name)

    @PutMapping("/shops/{shopId}/route")
    fun route(@PathVariable shopId: Long, @RequestBody body: PublishedMarketRoute) = reference.publishRoute(shopId, body.steps)
}
