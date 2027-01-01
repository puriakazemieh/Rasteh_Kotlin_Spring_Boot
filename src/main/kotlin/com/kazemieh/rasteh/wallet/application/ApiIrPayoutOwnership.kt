package com.kazemieh.rasteh.wallet.application

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import tools.jackson.databind.JsonNode
import java.net.http.HttpClient
import java.time.Duration
import java.util.UUID

@Component
class ApiIrPayoutOwnership internal constructor(private val token: String, private val client: RestClient) {
    @Autowired
    constructor(@Value("\${app.payout.ownership.apiir-token:}") token: String) : this(
        token, RestClient.builder().requestFactory(
            JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build())
                .apply { setReadTimeout(Duration.ofSeconds(5)) },
        ).build(),
    )

    val enabled: Boolean get() = token.isNotBlank()

    fun verify(phone: String, nationalCode: String, iban: String): PayoutOwnershipResult {
        val unavailable = PayoutOwnershipResult(PayoutOwnershipStatus.UNAVAILABLE)
        if (!enabled) return unavailable

        val identityMatches = inquire("ShahkarLite", mapOf("mobile" to phone, "nationalCode" to nationalCode))
        if (identityMatches == null) return unavailable
        val status = if (identityMatches) {
            val matches = inquire("IbanMatchPro", mapOf("iban" to iban, "nationalCode" to nationalCode))
                ?: return unavailable
            if (matches) PayoutOwnershipStatus.VERIFIED else PayoutOwnershipStatus.MISMATCH
        } else PayoutOwnershipStatus.IDENTITY_MISMATCH
        return PayoutOwnershipResult(status, "apiir-local:${UUID.randomUUID()}")
    }

    private fun inquire(operation: String, payload: Map<String, String>): Boolean? {
        val response = try {
            client.post().uri("https://s.api.ir/api/sw1/$operation")
                .headers { it.setBearerAuth(token) }
                .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                .body(payload).retrieve().body(JsonNode::class.java)
        } catch (_: RestClientException) {
            return null
        }
        val success = response?.get("success")
        val result = response?.get("data")
        return if (success?.isBoolean == true && success.booleanValue() && result?.isBoolean == true) {
            result.booleanValue()
        } else null
    }
}
