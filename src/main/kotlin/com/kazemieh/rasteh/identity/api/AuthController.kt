package com.kazemieh.rasteh.identity.api

import com.kazemieh.rasteh.identity.api.dto.*
import com.kazemieh.rasteh.identity.application.AuthService
import com.kazemieh.rasteh.shared.security.UserPrincipal
import jakarta.validation.Valid
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/auth")
class AuthController(
    private val authService: AuthService,
) {
    @PostMapping("/register")
    fun register(@Valid @RequestBody req: RegisterRequest, request: HttpServletRequest) = authService.register(req, clientKind(request))

    @PostMapping("/login")
    fun login(@Valid @RequestBody req: LoginRequest, request: HttpServletRequest) = authService.login(req, clientKind(request))

    @PostMapping("/send-login-otp")
    fun sendLoginOtp(@Valid @RequestBody req: SendLoginOtpRequest): ResponseEntity<LoginOtpDelivery> {
        val delivery = authService.sendLoginOtp(req)
        val response = ResponseEntity.status(if (delivery.sent) HttpStatus.OK else HttpStatus.TOO_MANY_REQUESTS)
            .cacheControl(CacheControl.noStore())
        if (!delivery.sent) response.header(HttpHeaders.RETRY_AFTER, delivery.retryAfterSeconds.toString())
        return response.body(delivery)
    }

    @PostMapping("/login-with-otp")
    fun loginWithOtp(@Valid @RequestBody req: LoginWithOtpRequest, request: HttpServletRequest) =
        authService.loginWithOtp(req, clientKind(request))

    @PostMapping("/refresh")
    fun refresh(@Valid @RequestBody req: RefreshRequest, request: HttpServletRequest) =
        authService.refresh(req, clientKind(request))

    @PostMapping("/logout")
    fun logout(@Valid @RequestBody req: LogoutRequest) = authService.logout(req)

    @PostMapping("/logout-all")
    fun logoutAll(@AuthenticationPrincipal principal: UserPrincipal) =
        authService.logoutAll(principal.id)

    @PostMapping("/forgot-password")
    fun forgotPassword(@Valid @RequestBody req: ForgotPasswordRequest) {
        authService.forgotPassword(req)
    }

    @PostMapping("/reset-password")
    fun resetPassword(@Valid @RequestBody req: ResetPasswordRequest) {
        authService.resetPassword(req)
    }

    @PostMapping("/reset-password-with-otp")
    fun resetPasswordWithOtp(@Valid @RequestBody req: ResetPasswordWithOtpRequest) {
        authService.resetPasswordWithOtp(req)
    }
}


private fun clientKind(request: HttpServletRequest): String =
    request.getHeader("X-Rasteh-Client")
        ?.takeIf { it in setOf("ANDROID", "IOS", "DESKTOP") } ?: "UNKNOWN"
