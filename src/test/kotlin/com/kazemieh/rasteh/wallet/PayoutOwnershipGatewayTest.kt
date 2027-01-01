package com.kazemieh.rasteh.wallet

import com.kazemieh.rasteh.wallet.application.HttpPayoutOwnershipGateway
import com.kazemieh.rasteh.wallet.application.PayoutOwnershipStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.mock.http.client.MockClientHttpRequest
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.*
import org.springframework.test.web.client.response.MockRestResponseCreators.*
import org.springframework.web.client.RestClient
import tools.jackson.databind.json.JsonMapper

class PayoutOwnershipGatewayTest {
    private val url = "https://bank-connector.example.invalid/ownership"
    private val iban = "IR062960000000100324200001"
    private val token = "test-only"
    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val gateway = HttpPayoutOwnershipGateway(url, token, builder.build())

    @Test
    fun `only accepts correlated definitive bank responses`() {
        expectReply(matched = true)
        expectReply(matched = false)
        expectReply(matched = true, wrongRequestId = true)
        expectReply(matched = true, reference = null)

        val match = gateway.verify(42, iban)
        assertThat(match.status).isEqualTo(PayoutOwnershipStatus.VERIFIED)
        assertThat(match.reference).isEqualTo("reference-1")
        assertThat(match.bankName).isEqualTo("ملت")
        assertThat(gateway.verify(42, iban).status).isEqualTo(PayoutOwnershipStatus.MISMATCH)
        assertThat(gateway.verify(42, iban).status).isEqualTo(PayoutOwnershipStatus.UNAVAILABLE)
        assertThat(gateway.verify(42, iban).status).isEqualTo(PayoutOwnershipStatus.UNAVAILABLE)
        server.verify()
    }

    @Test
    fun `missing configuration insecure endpoint or bank error leaves status unavailable`() {
        server.expect(requestTo(url)).andRespond(withServerError())

        assertThat(HttpPayoutOwnershipGateway(url, "", builder.build()).verify(42, iban).status)
            .isEqualTo(PayoutOwnershipStatus.UNAVAILABLE)
        assertThat(HttpPayoutOwnershipGateway("http://bank-connector.example.invalid", token, builder.build())
            .verify(42, iban).status).isEqualTo(PayoutOwnershipStatus.UNAVAILABLE)
        assertThat(gateway.verify(42, iban).status).isEqualTo(PayoutOwnershipStatus.UNAVAILABLE)
        server.verify()
    }

    private fun expectReply(matched: Boolean, wrongRequestId: Boolean = false, reference: String? = "reference-1") {
        server.expect(requestTo(url))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer $token"))
            .andExpect(jsonPath("$.sellerId").value(42))
            .andExpect(jsonPath("$.iban").value(iban))
            .andRespond { raw ->
                val request = JsonMapper.builder().build().readTree((raw as MockClientHttpRequest).bodyAsString)
                val id = if (wrongRequestId) "00000000-0000-0000-0000-000000000000" else request["requestId"].asText()
                val response = mapOf("requestId" to id, "matched" to matched, "reference" to reference, "bankName" to "ملت")
                val body = JsonMapper.builder().build().writeValueAsString(response)
                withSuccess(body, MediaType.APPLICATION_JSON).createResponse(raw)
            }
    }
}
