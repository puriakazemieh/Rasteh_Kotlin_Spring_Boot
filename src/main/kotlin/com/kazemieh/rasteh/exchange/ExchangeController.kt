package com.kazemieh.rasteh.exchange

import com.kazemieh.rasteh.shared.security.UserPrincipal
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/v1/exchange")
class ExchangeController(
    private val ads: Classifieds, private val finance: Financing, private val settlement: Settlement,
) {
    @GetMapping("/ads")
    fun browse() = ads.browse()

    @GetMapping("/ads/contacted")
    fun contacted(@AuthenticationPrincipal user: UserPrincipal) = ads.contacted(user.id)

    @GetMapping("/ads/{id}/messages")
    fun messages(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID) = ads.messages(user.id, id)

    @PostMapping("/ads/{id}/messages")
    fun send(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID, @RequestBody input: SendAdMessage) =
        ads.send(user.id, id, input)

    @GetMapping("/ads/mine")
    fun mine(@AuthenticationPrincipal user: UserPrincipal) = ads.mine(user.id)

    @PostMapping("/ads")
    fun create(@AuthenticationPrincipal user: UserPrincipal, @RequestBody input: ListingInput) = ads.create(user.id, input)

    @GetMapping("/ads/{id}")
    fun detail(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID) = ads.detail(user.id, id, false)

    @PostMapping("/ads/{id}/view")
    fun view(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID) = ads.view(user.id, id)

    @PostMapping("/ads/{id}/actions")
    fun change(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID, @RequestBody input: AdAction) =
        ads.change(user.id, id, input, false)

    @GetMapping("/credit/products/{id}")
    fun quote(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: Long) = finance.quote(user.id, id)

    @PostMapping("/credit/orders")
    fun purchase(@AuthenticationPrincipal user: UserPrincipal, @RequestBody input: Purchase) = finance.purchase(user.id, input)

    @GetMapping("/credit/orders")
    fun contracts(@AuthenticationPrincipal user: UserPrincipal) = finance.mine(user.id)

    @PostMapping("/credit/orders/{id}/pay")
    fun pay(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: Long, @RequestBody input: PayDue) =
        finance.pay(user.id, id, input)

    @GetMapping("/payouts")
    fun balances(@AuthenticationPrincipal user: UserPrincipal) = settlement.mine(user.id)

    @PostMapping("/payouts/{id}")
    fun request(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: Long, @RequestBody input: Payout) =
        settlement.request(user.id, id, input)
}

@RestController
@RequestMapping("/api/admin/exchange")
class ExchangeAdminController(private val ads: Classifieds, private val finance: Financing) {
    @GetMapping("/ads")
    fun queue() = ads.queue()

    @GetMapping("/ads/{id}")
    fun detail(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID) = ads.detail(user.id, id, true)

    @PostMapping("/ads/{id}/review")
    fun review(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: UUID, @RequestBody input: AdAction): Listing {
        valid(input.action in setOf("APPROVE", "REJECT"))
        return ads.change(user.id, id, input, true)
    }

    @PutMapping("/credit/{id}")
    fun grant(@AuthenticationPrincipal user: UserPrincipal, @PathVariable id: Long, @RequestBody input: CreditLimit): CreditLimit {
        allowed(user.authorities.any { it.authority == "ROLE_SUPERADMIN" })
        return finance.grant(user.id, id, input)
    }
}
