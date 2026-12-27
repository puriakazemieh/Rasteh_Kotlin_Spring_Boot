package com.kazemieh.rasteh.waitlist.domain

import java.security.MessageDigest

enum class WaitlistStatus {
    WAITING,
    CALLED,
    SERVED,
    NO_SHOW,
    CANCELLED,
}

object WaitlistEstimator {
    const val DEFAULT_MINUTES_PER_TICKET = 10

    fun estimateWaitMinutes(activeAheadCount: Int, minutesPerTicket: Int = DEFAULT_MINUTES_PER_TICKET): Int =
        (activeAheadCount.coerceAtLeast(0) * minutesPerTicket.coerceAtLeast(1)).coerceAtLeast(0)
}

object CheckInQrHasher {
    fun sha256Hex(rawSecret: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(rawSecret.trim().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun matches(rawSecret: String, storedHash: String): Boolean {
        if (rawSecret.isBlank() || storedHash.isBlank()) return false
        return MessageDigest.isEqual(
            sha256Hex(rawSecret).toByteArray(Charsets.UTF_8),
            storedHash.toByteArray(Charsets.UTF_8),
        )
    }
}
