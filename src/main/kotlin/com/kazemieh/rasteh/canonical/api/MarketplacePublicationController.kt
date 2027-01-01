package com.kazemieh.rasteh.canonical.api

import com.kazemieh.rasteh.canonical.application.MarketplacePublicationService
import com.kazemieh.rasteh.marketplace.api.dto.CreateProductRequest
import com.kazemieh.rasteh.marketplace.api.dto.UpdateProductRequest
import com.kazemieh.rasteh.shared.security.UserPrincipal
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/v1/offers/marketplace")
class MarketplacePublicationController(private val publications: MarketplacePublicationService) {
    @GetMapping("/{productId}/photo", produces = ["image/jpeg"])
    fun photo(@PathVariable productId: Long) = publications.photo(productId)

    @PostMapping
    fun publish(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestHeader("Idempotency-Key") requestId: UUID,
        @Valid @RequestBody request: CreateProductRequest,
    ) = publications.publish(principal.id, requestId, request)

    @PutMapping("/{productId}")
    fun changeVisibility(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable productId: Long,
        @RequestBody request: UpdateProductRequest,
    ) = publications.changeVisibility(principal.id, productId, request)

    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun archive(@AuthenticationPrincipal principal: UserPrincipal, @PathVariable productId: Long) {
        publications.archive(principal.id, productId)
    }
}
