package com.kazemieh.rasteh.identity.api.dto

data class LoginOtpDelivery(val sent: Boolean, val retryAfterSeconds: Long)
