package com.kazemieh.rasteh.wallet.api.controller

import com.kazemieh.rasteh.payment.application.PaymentService
import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.wallet.api.dto.*
import com.kazemieh.rasteh.wallet.application.WalletService
import com.kazemieh.rasteh.wallet.persistence.entity.TransactionType
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.math.BigDecimal

@RestController
@RequestMapping("/api/wallet")
@Tag(name = "Wallet")
@SecurityRequirement(name = "bearerAuth")
class WalletController(
    private val walletService: WalletService,
    private val paymentService: PaymentService
) {

    @GetMapping("/balance")
    fun getBalance(@AuthenticationPrincipal principal: UserPrincipal): WalletResponse =
        walletService.getBalance(principal.id)

    @GetMapping("/transactions")
    fun getTransactions(@AuthenticationPrincipal principal: UserPrincipal, pageable: Pageable): Page<WalletTransactionResponse> =
        walletService.getTransactions(principal.id, pageable)

    @PostMapping("/top-up")
    fun topUp(
        @AuthenticationPrincipal principal: UserPrincipal,
        @Valid @RequestBody req: TopUpRequest,
        @RequestHeader("Idempotency-Key") idempotencyKey: String,
    ): String? {
        val amountInRial = req.amount.movePointRight(1)
        if (amountInRial.stripTrailingZeros().scale() > 0 || amountInRial > java.math.BigDecimal("9999999999")) {
            throw com.kazemieh.rasteh.shared.error.BadRequestException("Invalid wallet top-up amount", "INVALID_PAYMENT_AMOUNT")
        }
        val tx = walletService.createPendingTransaction(
            userId = principal.id,
            amount = req.amount,
            type = TransactionType.DEPOSIT,
            description = "شارژ کیف پول (در انتظار پرداخت)"
        )
        
        return paymentService.startPayment(
            orderId = null,
            amount = amountInRial,
            userId = principal.id,
            walletTransactionId = tx.id,
            idempotencyKey = idempotencyKey,
        )
    }

    @PostMapping("/withdraw")
    fun withdraw(@AuthenticationPrincipal principal: UserPrincipal, @Valid @RequestBody req: WithdrawalRequest): WithdrawalRequestResponse =
        walletService.requestWithdrawal(principal.id, req)
}
