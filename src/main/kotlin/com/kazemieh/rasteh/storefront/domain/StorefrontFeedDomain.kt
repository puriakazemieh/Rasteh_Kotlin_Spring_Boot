package com.kazemieh.rasteh.storefront.domain

import java.net.InetAddress
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

enum class MerchantFeedType {
    WOOCOMMERCE,
    JSON_FEED,
    API_PUSH,
}

enum class FeedSyncStatus {
    SUCCESS,
    PARTIAL_FAILURE,
    FAILED,
}

data class FeedPushRow(
    val externalSku: String,
    val title: String,
    val priceMinorUnits: Long,
    val stockCount: Int,
)

data class FeedRowError(
    val rowIndex: Int,
    val externalSku: String,
    val reason: String,
)

data class FeedBatchEvaluation(
    val validRows: List<FeedPushRow>,
    val errors: List<FeedRowError>,
    val status: FeedSyncStatus,
)

/**
 * SSRF protection for merchant feed URLs.
 * Enforces HTTPS-only and rejects loopback, private, link-local, metadata, and local hostnames.
 */
object SsrfUrlGuard {
    private val blockedHosts = setOf(
        "localhost",
        "localhost.localdomain",
        "metadata.google.internal",
        "metadata",
        "169.254.169.254",
        "0.0.0.0",
        "::1",
    )

    fun validate(rawUrl: String) {
        val uri = try {
            URI(rawUrl.trim())
        } catch (ex: Exception) {
            throw IllegalArgumentException("Invalid feed URL syntax")
        }

        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            throw IllegalArgumentException("SSRF guard: only https:// feed URLs are allowed")
        }
        if (uri.userInfo != null) {
            throw IllegalArgumentException("SSRF guard: userinfo in URL is not allowed")
        }
        val host = uri.host?.lowercase()?.trimEnd('.')
            ?: throw IllegalArgumentException("SSRF guard: host is required")

        val unbracketed = host.removePrefix("[").removeSuffix("]")
        if (unbracketed in blockedHosts ||
            unbracketed.endsWith(".local") ||
            unbracketed.endsWith(".internal") ||
            unbracketed.endsWith(".localhost")
        ) {
            throw IllegalArgumentException("SSRF guard: host '$host' is forbidden")
        }

        // Reject literal private/loopback/link-local/multicast IPs immediately
        if (looksLikeIpLiteral(unbracketed)) {
            val addr = InetAddress.getByName(unbracketed)
            assertPublicAddress(addr, host)
        }
    }

    private fun looksLikeIpLiteral(host: String): Boolean =
        host.contains(':') || host.all { it.isDigit() || it == '.' }

    private fun assertPublicAddress(addr: InetAddress, originalHost: String) {
        val bytes = addr.address
        val isPrivateV4 = bytes.size == 4 && (
            (bytes[0].toInt() and 0xFF) == 10 ||
                ((bytes[0].toInt() and 0xFF) == 172 && ((bytes[1].toInt() and 0xFF) in 16..31)) ||
                ((bytes[0].toInt() and 0xFF) == 192 && (bytes[1].toInt() and 0xFF) == 168) ||
                ((bytes[0].toInt() and 0xFF) == 169 && (bytes[1].toInt() and 0xFF) == 254) ||
                (bytes[0].toInt() and 0xFF) == 127 ||
                (bytes[0].toInt() and 0xFF) == 0
            )
        val isUniqueLocalV6 = bytes.size == 16 && ((bytes[0].toInt() and 0xFE) == 0xFC)
        if (addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress ||
            isPrivateV4 ||
            isUniqueLocalV6
        ) {
            throw IllegalArgumentException("SSRF guard: private or non-routable IP '$originalHost' is forbidden")
        }
    }
}

object ApiKeyHasher {
    private val secureRandom = SecureRandom()

    fun generateRawKey(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return "rst_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun sha256Hex(rawKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawKey.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun matches(rawKey: String, storedHash: String): Boolean {
        if (rawKey.isBlank() || storedHash.isBlank()) return false
        val computed = sha256Hex(rawKey).toByteArray(Charsets.UTF_8)
        val expected = storedHash.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(computed, expected)
    }
}

object FeedRowValidator {
    fun evaluateBatch(rows: List<FeedPushRow>): FeedBatchEvaluation {
        val valid = mutableListOf<FeedPushRow>()
        val errors = mutableListOf<FeedRowError>()
        rows.forEachIndexed { idx, row ->
            val reason = when {
                row.externalSku.isBlank() -> "externalSku is required"
                row.title.isBlank() -> "title is required"
                row.priceMinorUnits <= 0L -> "priceMinorUnits must be positive IRR"
                row.stockCount < 0 -> "stockCount cannot be negative"
                else -> null
            }
            if (reason != null) {
                errors += FeedRowError(idx, row.externalSku, reason)
            } else {
                valid += row
            }
        }
        val status = when {
            errors.isEmpty() -> FeedSyncStatus.SUCCESS
            valid.isNotEmpty() -> FeedSyncStatus.PARTIAL_FAILURE
            else -> FeedSyncStatus.FAILED
        }
        return FeedBatchEvaluation(valid, errors, status)
    }
}
