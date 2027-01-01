package com.kazemieh.rasteh.rfq.api

import com.kazemieh.rasteh.rfq.application.RfqService
import com.kazemieh.rasteh.rfq.application.RfqWithQuotesView
import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class CreateRfqRequest(
    val cityId: Long? = null,
    val clusterId: UUID? = null,
    val categoryId: Long? = null,
    val title: String,
    val description: String? = null,
    val quantity: Int = 1,
    val idempotencyKey: String,
    val ttlHours: Long? = null,
)

data class SubmitQuoteRequest(
    val shopLocationId: UUID,
    val priceMinorUnits: Long,
    val availabilityNote: String? = null,
    val validHours: Long = 24,
    val shippingMinorUnits: Long? = null,
    val unitPriceMinorUnits: Long? = null,
)

@RestController
@RequestMapping("/api/v1/rfqs")
class RfqController(
    private val rfqService: RfqService,
) {
    @PostMapping
    fun create(@AuthenticationPrincipal principal: UserPrincipal, @RequestBody body: CreateRfqRequest) =
        rfqService.createRfq(
            userId = principal.id,
            cityId = body.cityId,
            clusterId = body.clusterId,
            categoryId = body.categoryId,
            title = body.title,
            description = body.description,
            quantity = body.quantity,
            idempotencyKey = body.idempotencyKey,
            ttlHours = body.ttlHours ?: 48,
        )

    @GetMapping("/mine")
    fun listMine(@AuthenticationPrincipal principal: UserPrincipal) = rfqService.listMyRfqs(principal.id)

    @GetMapping("/inbox")
    fun clusterInbox(@RequestParam clusterId: UUID) = rfqService.listOpenClusterRfqs(clusterId)

    @GetMapping("/{rfqId}")
    fun get(@AuthenticationPrincipal principal: UserPrincipal, @PathVariable rfqId: UUID): RfqWithQuotesView =
        rfqService.getRfqWithQuotes(principal.id, rfqId)

    @PostMapping("/{rfqId}/quotes")
    fun submitQuote(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable rfqId: UUID,
        @RequestBody body: SubmitQuoteRequest,
    ) = rfqService.submitQuote(
        merchantUserId = principal.id,
        rfqId = rfqId,
        shopLocationId = body.shopLocationId,
        priceMinorUnits = body.priceMinorUnits,
        availabilityNote = body.availabilityNote,
        validHours = body.validHours,
        shippingMinorUnits = body.shippingMinorUnits ?: 0,
        unitPriceMinorUnits = body.unitPriceMinorUnits,
    )

    @PostMapping("/{rfqId}/quotes/{quoteId}/accept")
    fun acceptQuote(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable rfqId: UUID,
        @PathVariable quoteId: UUID,
    ): RfqWithQuotesView = rfqService.acceptQuote(principal.id, rfqId, quoteId)
}
