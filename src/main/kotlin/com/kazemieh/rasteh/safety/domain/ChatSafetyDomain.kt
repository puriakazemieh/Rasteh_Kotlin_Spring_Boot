package com.kazemieh.rasteh.safety.domain

import java.time.Clock
import java.time.ZoneId

enum class SafetySeverity {
    LOW,
    MEDIUM,
    HIGH,
}

enum class SafetyRuleCode {
    PHISHING_PAYMENT_LINK,
    ADVANCE_DEPOSIT_REQUEST,
    SUSPICIOUS_CARD_NUMBER,
}

data class SafetyFinding(
    val ruleCode: SafetyRuleCode,
    val severity: SafetySeverity,
    val warningBannerFa: String,
)

data class ChatSafetyScanResult(
    val flagged: Boolean,
    val highestSeverity: SafetySeverity?,
    val findings: List<SafetyFinding>,
    val primaryWarningBannerFa: String?,
)

/**
 * Pure, deterministic anti-scam scanner for buyer-seller chat messages.
 * Designed to warn without censoring legitimate local commerce conversations.
 */
object ChatSafetyScanner {
    private val urlRegex = Regex("""https?://([^\s/]+)([^\s]*)""", RegexOption.IGNORE_CASE)
    private val suspiciousShorteners = setOf("bit.ly", "tinyurl.com", "t.co", "yun.ir", "b2n.ir", "zil.ink")
    private val suspiciousTlds = setOf(".xyz", ".top", ".tk", ".ml", ".ga", ".cf", ".ru", ".click", ".buzz")
    private val paymentSpoofTokens = listOf("shaparak", "dargah", "pardakht", "pay", "mellat", "saman", "zarin", "sadad", "behpardakht")
    private val ipHostRegex = Regex("""^\d{1,3}(\.\d{1,3}){3}(:\d+)?$""")

    private val depositKeywords = listOf(
        "بیعانه",
        "کارت به کارت",
        "کارت‌به‌کارت",
        "کارت ب کارت",
        "پیش پرداخت",
        "پیش‌پرداخت",
        "واریز کن",
        "واریز کنید",
        "فیش واریز",
    )

    // 16-digit Iranian bank card prefixes (with optional dashes or spaces)
    private val iranCardRegex = Regex(
        """(?<!\d)(?:6037|5892|6276|6279|6037|6280|6277|6274|6221|6391|6278|6219|6393|6396|6281|5022|5028|5029|5047|5054|5057|5058|5859|6104|6362|6367|6369|6395)[\s-]?\d{4}[\s-]?\d{4}[\s-]?\d{4}(?!\d)"""
    )

    private val persianDigits = mapOf(
        '۰' to '0', '۱' to '1', '۲' to '2', '۳' to '3', '۴' to '4',
        '۵' to '5', '۶' to '6', '۷' to '7', '۸' to '8', '۹' to '9',
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
        '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9',
    )

    fun scan(messageBody: String): ChatSafetyScanResult {
        val normalized = normalizeDigits(messageBody).trim()
        if (normalized.isEmpty()) {
            return ChatSafetyScanResult(false, null, emptyList(), null)
        }

        val findings = mutableListOf<SafetyFinding>()

        // 1. Phishing / spoofed payment links
        val urls = urlRegex.findAll(normalized).toList()
        val hasPhishingLink = urls.any { match ->
            val host = match.groupValues[1].lowercase().substringBefore(':')
            val fullUrl = match.value.lowercase()
            val isIpHost = ipHostRegex.matches(host)
            val isShortener = host in suspiciousShorteners
            val hasSuspiciousTld = suspiciousTlds.any { host.endsWith(it) }
            val spoofsPayment = paymentSpoofTokens.any { token ->
                fullUrl.contains(token) && !host.endsWith(".shaparak.ir") && host != "rasteh.ir" && !host.endsWith(".rasteh.ir")
            }
            isIpHost || isShortener || hasSuspiciousTld || spoofsPayment
        }
        if (hasPhishingLink) {
            findings += SafetyFinding(
                ruleCode = SafetyRuleCode.PHISHING_PAYMENT_LINK,
                severity = SafetySeverity.HIGH,
                warningBannerFa = "هشدار امنیتی: لینک مشکوک پرداخت شناسایی شد. هرگز اطلاعات کارت بانکی یا رمز پویا را در لینک‌های ناشناس وارد نکنید.",
            )
        }

        // 2. Card-to-card / advance deposit request
        val lower = normalized.lowercase()
        if (depositKeywords.any { lower.contains(it) }) {
            findings += SafetyFinding(
                ruleCode = SafetyRuleCode.ADVANCE_DEPOSIT_REQUEST,
                severity = SafetySeverity.MEDIUM,
                warningBannerFa = "توصیه ایمنی راسته: پیش از رویت حضوری کالا در مغازه یا استفاده از پرداخت امن، از واریز بیعانه کارت‌به‌کارت خودداری کنید.",
            )
        }

        // 3. Suspicious 16-digit card number shared in chat
        if (iranCardRegex.containsMatchIn(normalized)) {
            findings += SafetyFinding(
                ruleCode = SafetyRuleCode.SUSPICIOUS_CARD_NUMBER,
                severity = SafetySeverity.HIGH,
                warningBannerFa = "هشدار پرداخت مستقیم: شماره کارت در گفتگو شناسایی شد. راسته هیچ مسئولیتی در قبال واریز مستقیم کارت‌به‌کارت خارج از سیستم ندارد.",
            )
        }

        val highest = findings.maxByOrNull { it.severity.ordinal }?.severity
        val primaryBanner = findings.maxByOrNull { it.severity.ordinal }?.warningBannerFa
        return ChatSafetyScanResult(
            flagged = findings.isNotEmpty(),
            highestSeverity = highest,
            findings = findings,
            primaryWarningBannerFa = primaryBanner,
        )
    }

    private fun normalizeDigits(input: String): String =
        buildString(input.length) {
            for (ch in input) {
                append(persianDigits[ch] ?: ch)
            }
        }
}

enum class SafeDealStatus {
    OFFERED,
    FUNDED,
    DELIVERED,
    RELEASED,
    DISPUTED,
    REFUNDED,
    CANCELLED,
}

object SafeDealStateMachine {
    private val allowedTransitions: Map<SafeDealStatus, Set<SafeDealStatus>> = mapOf(
        SafeDealStatus.OFFERED to setOf(SafeDealStatus.FUNDED, SafeDealStatus.CANCELLED),
        SafeDealStatus.FUNDED to setOf(SafeDealStatus.DELIVERED, SafeDealStatus.DISPUTED, SafeDealStatus.REFUNDED),
        SafeDealStatus.DELIVERED to setOf(SafeDealStatus.RELEASED, SafeDealStatus.DISPUTED, SafeDealStatus.REFUNDED),
        SafeDealStatus.DISPUTED to setOf(SafeDealStatus.RELEASED, SafeDealStatus.REFUNDED),
        SafeDealStatus.RELEASED to emptySet(),
        SafeDealStatus.REFUNDED to emptySet(),
        SafeDealStatus.CANCELLED to emptySet(),
    )

    fun canTransition(from: SafeDealStatus, to: SafeDealStatus): Boolean =
        allowedTransitions[from]?.contains(to) == true

    fun requireTransition(from: SafeDealStatus, to: SafeDealStatus) {
        require(canTransition(from, to)) {
            "Invalid Safe Deal transition from $from to $to"
        }
    }
}

data class EscrowPartnerRequest(
    val buyerUserId: Long,
    val sellerUserId: Long,
    val shopLocationId: Long,
    val amountMinorUnits: Long,
    val idempotencyKey: String,
)

data class EscrowPartnerResponse(
    val partnerCode: String,
    val partnerRef: String,
    val checkoutUrl: String?,
)

/**
 * External licensed escrow partner contract (e.g., Toman or licensed PSP escrow).
 * Rasteh NEVER holds customer funds internally.
 */
interface EscrowPartnerAdapter {
    fun isEnabled(): Boolean
    fun initiateEscrow(request: EscrowPartnerRequest): EscrowPartnerResponse
    fun releaseEscrow(partnerRef: String, idempotencyKey: String)
    fun refundEscrow(partnerRef: String, idempotencyKey: String)
}

class FailClosedEscrowPartnerAdapter : EscrowPartnerAdapter {
    override fun isEnabled(): Boolean = false

    override fun initiateEscrow(request: EscrowPartnerRequest): EscrowPartnerResponse {
        throw IllegalStateException(
            "Partner Safe Deal escrow is disabled (fail-closed). No internal escrow custody is permitted."
        )
    }

    override fun releaseEscrow(partnerRef: String, idempotencyKey: String) {
        throw IllegalStateException("Partner Safe Deal escrow is disabled (fail-closed).")
    }

    override fun refundEscrow(partnerRef: String, idempotencyKey: String) {
        throw IllegalStateException("Partner Safe Deal escrow is disabled (fail-closed).")
    }
}

object ContactPrivacyEvaluator {
    private val tehranZone: ZoneId = ZoneId.of("Asia/Tehran")

    fun isPhoneRevealAllowedNow(
        revealPhoneEnabled: Boolean,
        hideOutsideBusinessHours: Boolean,
        businessStartHour: Int,
        businessEndHour: Int,
        clock: Clock,
    ): Boolean {
        if (!revealPhoneEnabled) return false
        if (!hideOutsideBusinessHours) return true
        val hour = clock.instant().atZone(tehranZone).hour
        return if (businessStartHour <= businessEndHour) {
            hour in businessStartHour until businessEndHour
        } else {
            hour >= businessStartHour || hour < businessEndHour
        }
    }
}
