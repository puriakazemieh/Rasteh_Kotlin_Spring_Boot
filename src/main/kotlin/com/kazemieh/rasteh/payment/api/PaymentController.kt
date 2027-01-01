package com.kazemieh.rasteh.payment.api

import com.kazemieh.rasteh.order.application.OrderService
import com.kazemieh.rasteh.payment.api.dto.PaymentRequestDto
import com.kazemieh.rasteh.payment.api.dto.PaymentResponseDto
import com.kazemieh.rasteh.payment.application.PaymentService
import com.kazemieh.rasteh.shared.security.UserPrincipal
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/payment")
class PaymentController(
    private val paymentService: PaymentService,
    private val orderService: OrderService,
    private val receipts: com.kazemieh.rasteh.payment.application.CheckoutReceipts? = null,
    @org.springframework.beans.factory.annotation.Value("\${app.payment.return-url:myapp://payment-result}")
    private val returnUrl: String = "myapp://payment-result",
) {
    init {
        val uri = java.net.URI.create(returnUrl)
        require(returnUrl == "myapp://payment-result" ||
            (uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null))
    }

    @PostMapping("/request")
    fun requestPayment(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody request: PaymentRequestDto,
    ): ResponseEntity<PaymentResponseDto> {
        val orderIdLong = request.orderId.toLongOrNull()
            ?: throw IllegalArgumentException("Invalid Order ID format")

        val order = orderService.getMyOrder(principal.id, orderIdLong)
        val amount = order.gatewayPaidAmount

        val paymentUrl = paymentService.startPayment(
            orderId = orderIdLong,
            amount = amount,
            userId = principal.id,
            idempotencyKey = if (orderService.isQuotedOrder(principal.id, orderIdLong)) "quoted-order-$orderIdLong"
                else request.idempotencyKey,
        )

        return if (paymentUrl != null) {
            ResponseEntity.ok(PaymentResponseDto(paymentUrl))
        } else {
             ResponseEntity.internalServerError().build()
        }
    }

    @GetMapping("/receipt/{id}")
    fun receipt(@AuthenticationPrincipal principal: UserPrincipal, @PathVariable id: String) =
        checkNotNull(receipts).get(principal.id, id)

    @GetMapping("/callback")
    fun handleCallback(
        @RequestParam(value = "Authority", required = false) authority: String?,
        @RequestParam(value = "Status", required = false) status: String?,
        response: HttpServletResponse
    ) {
        val validAuthority = authority?.takeIf { it.isNotBlank() && it.length <= 100 }
        val success = validAuthority != null && status != null && paymentService.verifyPayment(validAuthority, status)
        val suffix = validAuthority?.let { receipts?.linkId(it) }?.let { "&orderId=$it" }.orEmpty()
        val result = if (success) "success" else "failed"
        response.sendRedirect("$returnUrl?status=$result$suffix")
    }
}
