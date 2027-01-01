package com.kazemieh.rasteh.wallet.application

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.http.client.JdkClientHttpRequestFactory
import java.net.URI
import java.net.http.HttpClient
import java.time.Duration
import java.util.UUID

enum class PayoutOwnershipStatus { UNCHECKED, VERIFIED, MISMATCH, IDENTITY_MISMATCH, UNAVAILABLE, EXPIRED }

data class PayoutOwnershipResult(
    val status: PayoutOwnershipStatus,
    val reference: String? = null,
    val bankName: String? = null,
)

interface PayoutOwnershipGateway {
    fun verify(sellerId: Long, iban: String): PayoutOwnershipResult
}

/** The configured banking connector resolves the seller's verified identity and performs the match. */
@Component
class HttpPayoutOwnershipGateway internal constructor(
    private val endpoint: String,
    private val token: String,
    private val client: RestClient,
) : PayoutOwnershipGateway {
    @Autowired
    constructor(
        @Value("\${app.payout.ownership.url:}") endpoint: String,
        @Value("\${app.payout.ownership.token:}") token: String,
    ) : this(endpoint, token, RestClient.builder().requestFactory(
        JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build())
            .apply { setReadTimeout(Duration.ofSeconds(5)) },
    ).build())

    private data class MatchRequest(val requestId: UUID, val sellerId: Long, val iban: String)
    private data class MatchResponse(
        val requestId: UUID?,
        val matched: Boolean?,
        val reference: String?,
        val bankName: String?,
    )

    override fun verify(sellerId: Long, iban: String): PayoutOwnershipResult {
        val unavailable = PayoutOwnershipResult(PayoutOwnershipStatus.UNAVAILABLE)
        if (endpoint.isBlank() || token.isBlank()) return unavailable
        val uri = try { URI.create(endpoint) } catch (_: IllegalArgumentException) { return unavailable }
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.query != null || uri.fragment != null
        ) return unavailable
        val request = MatchRequest(UUID.randomUUID(), sellerId, iban)
        val response = try {
            client.post().uri(uri)
                .headers { it.setBearerAuth(token) }
                .contentType(MediaType.APPLICATION_JSON)
                .body(request).retrieve().body(MatchResponse::class.java)
        } catch (_: RestClientException) {
            return unavailable
        }
        val reference = response?.reference?.trim()?.takeIf { it.isNotEmpty() && it.length <= 160 }
        if (response?.requestId != request.requestId || response.matched == null || reference == null) return unavailable
        return PayoutOwnershipResult(
            if (response.matched) PayoutOwnershipStatus.VERIFIED else PayoutOwnershipStatus.MISMATCH,
            reference,
            response.bankName?.trim()?.takeIf { it.isNotEmpty() && it.length <= 120 && it.none(Char::isISOControl) },
        )
    }
}
