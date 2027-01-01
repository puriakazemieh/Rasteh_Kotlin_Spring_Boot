package com.kazemieh.rasteh.services

import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.services.entity.GiftCardEntity
import com.kazemieh.rasteh.shared.SmsService
import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.shared.error.ConflictException
import com.kazemieh.rasteh.shared.error.NotFoundException
import com.kazemieh.rasteh.wallet.application.WalletService
import com.kazemieh.rasteh.wallet.persistence.entity.TransactionType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.math.BigDecimal
import java.security.SecureRandom
import java.time.OffsetDateTime

@Service
class GiftCardService(
    private val repository: GiftCardRepository,
    private val users: UserRepository,
    private val wallet: WalletService,
    private val transactions: TransactionTemplate,
    private val jdbc: JdbcTemplate,
    private val sms: SmsService,
) {
    private val random = SecureRandom()
    private val alphabet = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    // Wallet and gift amounts are whole toman. Commit the debit and code together before contacting the SMS provider.
    fun issue(userId: Long, request: CreateGiftCardRequest): GiftCardResponse {
        val input = purchase(request)
        val card = checkNotNull(transactions.execute {
            users.lockAccount(userId) ?: throw NotFoundException("Account not found", "USER_NOT_FOUND")
            val existing = repository.findByPurchaserIdAndPurchaseKey(userId, request.key)
            if (existing != null) {
                if (existing.initialAmount.compareTo(input.amount) != 0 || existing.recipientName != input.recipientName ||
                    existing.recipientPhone != input.recipientPhone || existing.giftNote != input.note ||
                    (existing.smsStatus != "NOT_REQUESTED") != input.sendSms
                ) throw ConflictException("Gift purchase details changed", "GIFT_REQUEST_CHANGED")
                return@execute existing
            }

            val code = generateSequence(::generateCode).first { repository.findByCode(it) == null }
            val debit = wallet.addTransaction(userId, input.amount.negate(), TransactionType.PURCHASE, "خرید کارت هدیه",
                "gift-purchase:${request.key}")
            repository.save(GiftCardEntity(code = code, initialAmount = input.amount, balance = input.amount,
                ownerUserId = userId, purchaserId = userId, purchaseKey = request.key, debitId = debit.id,
                recipientName = input.recipientName, recipientPhone = input.recipientPhone, giftNote = input.note,
                smsStatus = if (input.sendSms) "PENDING" else "NOT_REQUESTED"))
        })
        sendPendingSms(card)
        return checkNotNull(transactions.execute {
            receipt(repository.findById(card.id).orElseThrow(), userId)
        })
    }

    @Transactional
    fun redeem(userId: Long, request: RedeemGiftCardRequest): GiftCardResponse {
        val card = repository.lockByCode(request.code.trim().uppercase())
            ?: throw BadRequestException("Gift card not found", "INVALID_GIFT_CODE")
        if (card.redeemedAt != null) {
            if (card.ownerUserId == userId) return receipt(card, userId)
            throw ConflictException("Gift card was already redeemed", "GIFT_ALREADY_REDEEMED")
        }
        if (card.debitId != null) {
            wallet.addTransaction(userId, card.balance, TransactionType.ADJUSTMENT, "اعتبار کارت هدیه", "gift-redeem:${card.id}")
            card.balance = BigDecimal.ZERO
        }
        // Legacy cards were issued without a funding debit and cannot be converted into wallet credit.
        card.ownerUserId = userId
        card.redeemedAt = OffsetDateTime.now()
        return receipt(card, userId)
    }

    @Transactional(readOnly = true)
    fun listMine(userId: Long) =
        repository.findAllByOwnerUserIdOrPurchaserIdOrderByIdDesc(userId, userId).map { receipt(it, userId) }

    private fun sendPendingSms(card: GiftCardEntity) {
        if (card.smsStatus != "PENDING") return
        val claimed = transactions.execute {
            jdbc.update("update gift_cards set sms_status = 'ATTEMPTING' where id = ? and sms_status = 'PENDING'", card.id)
        }
        if (claimed != 1) return
        val message = listOfNotNull(
            card.recipientName?.let { "هدیه برای $it" },
            card.giftNote,
            "کد کارت هدیهٔ راسته: ${card.code}",
        ).joinToString("\n")
        val sent = sms.sendSms(requireNotNull(card.recipientPhone), message)
        transactions.executeWithoutResult {
            jdbc.update("update gift_cards set sms_status = ? where id = ? and sms_status = 'ATTEMPTING'",
                if (sent) "SENT" else "UNCONFIRMED", card.id)
        }
    }

    private fun receipt(card: GiftCardEntity, userId: Long): GiftCardResponse {
        val purchaser = card.purchaserId == userId
        val redeemed = card.redeemedAt != null
        return GiftCardResponse(card.id, card.code, card.initialAmount, card.balance,
            card.ownerUserId.takeIf { it == userId }, card.createdAt,
            chargedAmount = card.initialAmount.takeIf { purchaser && card.debitId != null },
            debitId = card.debitId.takeIf { purchaser },
            smsStatus = if (purchaser) card.smsStatus else "NOT_REQUESTED",
            redeemed = redeemed,
            walletCreditedAmount = card.initialAmount.takeIf { redeemed && card.debitId != null && card.ownerUserId == userId },
        )
    }

    private fun generateCode() = buildString { repeat(16) { append(alphabet[random.nextInt(alphabet.length)]) } }

    private fun purchase(request: CreateGiftCardRequest): CreateGiftCardRequest {
        val amount = request.amount.stripTrailingZeros()
        if (amount.scale() > 0 || amount < BigDecimal.ONE || amount > BigDecimal(10_000_000)) throw invalid()
        val name = optionalText(request.recipientName, 80)
        val note = optionalText(request.note, 300)
        val phone = request.recipientPhone?.trim()?.takeIf(String::isNotEmpty)?.let { raw ->
            val clean = raw.filterNot { it.isWhitespace() || it == '-' }.map { it.digitToIntOrNull()?.digitToChar() ?: it }
                .joinToString("")
            val local = when {
                clean.startsWith("+98") -> "0" + clean.drop(3)
                clean.startsWith("0098") -> "0" + clean.drop(4)
                else -> clean
            }
            local.takeIf { it.matches(Regex("09[0-9]{9}")) } ?: throw invalid()
        }
        if (request.sendSms && phone == null) throw invalid()
        return request.copy(amount = amount, recipientName = name, recipientPhone = phone, note = note)
    }

    private fun optionalText(raw: String?, max: Int): String? {
        val text = raw?.trim()?.takeIf(String::isNotEmpty) ?: return null
        if (text.length > max || text.any { it.isISOControl() }) throw invalid()
        return text
    }

    private fun invalid() = BadRequestException("Invalid gift purchase details", "INVALID_GIFT_PURCHASE")
}
