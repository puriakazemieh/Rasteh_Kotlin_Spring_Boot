package com.kazemieh.rasteh.exchange

import com.kazemieh.rasteh.shared.error.BadRequestException
import com.kazemieh.rasteh.shared.error.ForbiddenException
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import java.time.LocalDate
import java.time.ZoneId

@Configuration
@EnableConfigurationProperties(ExchangePolicy::class)
class ExchangeConfiguration

@ConfigurationProperties("app.exchange")
data class ExchangePolicy(
    val maxCredit: Long = 5_000_000,
    val count: Int = 4,
    val intervalDays: Int = 30,
    val feeBps: Int = 500,
    val promotionCost: Long = 35_000,
    val promotionDays: Int = 7,
    val urgentCost: Long = 55_000,
    val extensionCost: Long = 25_000,
    val urgentDays: Int = 3,
    val extensionDays: Int = 30,
) {
    init {
        require(maxCredit in 1..9_999_999_999 && count in 2..24 && intervalDays in 1..365)
        require(urgentCost in 1..9_999_999_999 && extensionCost in 1..9_999_999_999)
        require(urgentDays in 1..90 && extensionDays in 1..365)
        require(feeBps in 0..9999 && promotionCost in 1..9_999_999_999 && promotionDays in 1..90)
    }

    fun schedule(total: Long, start: LocalDate = LocalDate.now(ZoneId.of("Asia/Tehran"))): List<Due> {
        valid(total in count.toLong()..maxCredit)
        return (1..count).map { n ->
            val amount = total / count + if (n <= total % count) 1 else 0
            Due(n, amount, start.plusDays((n - 1L) * intervalDays).toString(), false)
        }
    }
}

internal fun valid(ok: Boolean) {
    if (!ok) throw BadRequestException("Invalid or outdated request", "EXCHANGE_INVALID")
}

internal fun allowed(ok: Boolean) {
    if (!ok) throw ForbiddenException("Not permitted", "EXCHANGE_FORBIDDEN")
}
