package com.kazemieh.rasteh.wallet

import com.kazemieh.rasteh.wallet.application.ApiIrPayoutOwnership
import com.kazemieh.rasteh.wallet.application.PayoutOwnershipStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.*
import org.springframework.test.web.client.response.MockRestResponseCreators.*
import org.springframework.web.client.RestClient

class ApiIrPayoutOwnershipTest {
    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val verifier = ApiIrPayoutOwnership("fixture-token", builder.build())
    private val phone = "09120000678"
    private val nationalCode = "0010007700"
    private val iban = "IR062960000000100324200001"

    @Test
    fun `checks phone identity before checking the same national code against the IBAN`() {
        expect("ShahkarLite", "$.mobile", phone, """{"success":true,"code":200,"data":true}""")
        expect("IbanMatchPro", "$.iban", iban, """{"success":true,"code":200,"data":true}""")
        val proof = verifier.verify(phone, nationalCode, iban)
        assertThat(proof.status).isEqualTo(PayoutOwnershipStatus.VERIFIED)
        assertThat(proof.reference).startsWith("apiir-local:")
        server.verify()
    }

    @Test
    fun `a phone mismatch stops before the bank and strings are not accepted as Booleans`() {
        expect("ShahkarLite", "$.mobile", phone, """{"success":true,"code":200,"data":false}""")
        expect("ShahkarLite", "$.mobile", phone, """{"success":true,"code":200,"data":"true"}""")
        assertThat(verifier.verify(phone, nationalCode, iban).status).isEqualTo(PayoutOwnershipStatus.IDENTITY_MISMATCH)
        assertThat(verifier.verify(phone, nationalCode, iban).status).isEqualTo(PayoutOwnershipStatus.UNAVAILABLE)
        server.verify()
    }

    @Test
    fun `bank mismatch is distinct from failed or disabled service`() {
        expect("ShahkarLite", "$.mobile", phone, """{"success":true,"data":true}""")
        expect("IbanMatchPro", "$.iban", iban, """{"success":true,"data":false}""")
        expect("ShahkarLite", "$.mobile", phone, """{"success":false,"data":true}""")
        assertThat(verifier.verify(phone, nationalCode, iban).status).isEqualTo(PayoutOwnershipStatus.MISMATCH)
        assertThat(verifier.verify(phone, nationalCode, iban).status).isEqualTo(PayoutOwnershipStatus.UNAVAILABLE)
        assertThat(ApiIrPayoutOwnership("", builder.build()).verify(phone, nationalCode, iban).status)
            .isEqualTo(PayoutOwnershipStatus.UNAVAILABLE)
        server.verify()
    }

    private fun expect(operation: String, field: String, value: String, response: String) {
        server.expect(requestTo("https://s.api.ir/api/sw1/$operation"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer fixture-token"))
            .andExpect(jsonPath("$.nationalCode").value(nationalCode))
            .andExpect(jsonPath(field).value(value))
            .andRespond(withSuccess(response, MediaType.APPLICATION_JSON))
    }
}
