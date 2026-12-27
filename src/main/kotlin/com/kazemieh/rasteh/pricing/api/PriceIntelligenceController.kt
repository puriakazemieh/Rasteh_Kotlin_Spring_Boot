package com.kazemieh.rasteh.pricing.api

import com.kazemieh.rasteh.pricing.application.PriceIntelligenceService
import com.kazemieh.rasteh.pricing.domain.DailyPricePoint
import com.kazemieh.rasteh.pricing.domain.ProductComparisonResponse
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class UpsertPriceAlertRequest(val targetPriceMinorUnits: Long)

@RestController
@RequestMapping("/api/v1/products")
class ProductPriceIntelligenceController(
    private val priceIntelligenceService: PriceIntelligenceService,
) {
    @GetMapping("/{productId}/offers/compare")
    fun compareOffers(
        @PathVariable productId: UUID,
        @RequestParam(required = false) lat: Double?,
        @RequestParam(required = false) lng: Double?,
    ): ProductComparisonResponse = priceIntelligenceService.compareProductOffers(productId, lat, lng)

    @GetMapping("/{productId}/price-history")
    fun priceHistory(
        @PathVariable productId: UUID,
        @RequestParam(defaultValue = "30") days: Int,
    ): List<DailyPricePoint> = priceIntelligenceService.getDailyPriceHistory(productId, days)
}

@RestController
@RequestMapping("/api/v1/price-alerts")
class PriceDropAlertController(
    private val priceIntelligenceService: PriceIntelligenceService,
) {
    @GetMapping
    fun listMine(@AuthenticationPrincipal principal: UserPrincipal) =
        priceIntelligenceService.listMyAlerts(principal.id)

    @PutMapping("/{productId}")
    fun upsert(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable productId: UUID,
        @RequestBody body: UpsertPriceAlertRequest,
    ) = priceIntelligenceService.upsertAlert(principal.id, productId, body.targetPriceMinorUnits)

    @DeleteMapping("/{productId}")
    fun disable(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable productId: UUID,
    ): ResponseEntity<Void> {
        priceIntelligenceService.disableAlert(principal.id, productId)
        return ResponseEntity.noContent().build()
    }
}
