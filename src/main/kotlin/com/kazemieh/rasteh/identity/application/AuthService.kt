package com.kazemieh.rasteh.identity.application

import com.kazemieh.rasteh.identity.api.dto.*
import com.kazemieh.rasteh.identity.api.mapper.UserMapper
import com.kazemieh.rasteh.identity.application.exception.*
import com.kazemieh.rasteh.identity.persistence.UserRepository
import com.kazemieh.rasteh.identity.persistence.entity.UserEntity
import com.kazemieh.rasteh.shared.EmailService
import com.kazemieh.rasteh.shared.SmsService
import com.kazemieh.rasteh.shared.security.jwt.JwtService
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.util.*
import java.security.SecureRandom
import java.time.Duration
import org.springframework.http.HttpStatus
import com.kazemieh.rasteh.shared.error.ApiException

@Service
class AuthService(
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    private val authManager: AuthenticationManager,
    private val jwtService: JwtService,
    private val refreshTokenService: RefreshTokenService,
    private val emailService: EmailService,
    private val smsService: SmsService,
    @Value("\${app.frontend-url:http://localhost:3000}") private val frontendUrl: String,
    @Value("\${app.auth.login-otp-resend-seconds:120}") private val otpResendSeconds: Long = 120,
) {

    private val otpRandom = SecureRandom()

    init {
        require(otpResendSeconds in 1..300)
    }

    @Transactional
    fun register(req: RegisterRequest, client: String = "UNKNOWN"): AuthResponse {
        if (req.email == null && req.mobile == null) {
            throw InvalidCredentialsException("Email or mobile is required")
        }

        req.email?.let {
            if (userRepository.existsByEmail(it)) throw EmailAlreadyExistsException(it)
        }
        req.mobile?.let {
            if (userRepository.existsByPhone(it)) throw MobileAlreadyExistsException(it)
        }

        val hash = passwordEncoder.encode(req.password) ?: throw InvalidCredentialsException("Password is required")
        val saved = userRepository.save(
            UserEntity(
                email = req.email,
                phone = req.mobile,
                passwordHash = hash
            )
        )

        return response(saved, refreshTokenService.issueFor(saved, client))
    }

    @Transactional
    fun login(req: LoginRequest, client: String = "UNKNOWN"): AuthResponse {
        val user = userRepository.findByEmailOrPhone(req.username, req.username) ?: throw InvalidCredentialsException()

        try {
            authManager.authenticate(UsernamePasswordAuthenticationToken(req.username, req.password))
        } catch (_: BadCredentialsException) {
            throw InvalidCredentialsException()
        }

        if (!user.isActive) throw UserInactiveException()

        return response(user, refreshTokenService.issueFor(user, client))
    }

    @Transactional
    fun sendLoginOtp(req: SendLoginOtpRequest): LoginOtpDelivery {
        val user = userRepository.lockByPhone(req.mobile) ?: throw UserNotFoundException(req.mobile)
        if (!user.isActive) throw UserInactiveException()
        val now = OffsetDateTime.now()
        val next = user.loginOtpResendAt
        if (next != null && next.isAfter(now)) {
            val wait = Duration.between(now, next)
            return LoginOtpDelivery(false, wait.seconds + if (wait.nano > 0) 1 else 0)
        }

        val otp = generateOtp()
        if (!smsService.sendSms(requireNotNull(user.phone), "Your login OTP code is: $otp")) {
            throw ApiException("Could not deliver login code", "OTP_DELIVERY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE)
        }
        val sentAt = OffsetDateTime.now()
        user.loginOtpCode = otp
        user.loginOtpPhone = req.mobile
        user.loginOtpExpiresAt = sentAt.plusMinutes(5)
        user.loginOtpResendAt = sentAt.plusSeconds(otpResendSeconds)
        return LoginOtpDelivery(true, otpResendSeconds)
    }

    @Transactional
    fun loginWithOtp(req: LoginWithOtpRequest, client: String = "UNKNOWN"): AuthResponse {
        val user = userRepository.lockByPhone(req.mobile) ?: throw UserNotFoundException(req.mobile)
        if (!user.isActive) throw UserInactiveException()
        if (user.loginOtpPhone != req.mobile || user.loginOtpCode != req.otpCode ||
            user.loginOtpExpiresAt?.isAfter(OffsetDateTime.now()) != true
        ) {
            throw InvalidOtpException()
        }
        user.loginOtpCode = null
        user.loginOtpPhone = null
        user.loginOtpExpiresAt = null
        return response(user, refreshTokenService.issueFor(user, client, otpVerifiedPhone = req.mobile))
    }

    @Transactional(noRollbackFor = [InvalidCredentialsException::class])
    fun refresh(req: RefreshRequest, client: String = "UNKNOWN"): AuthResponse {
        val (user, session) = refreshTokenService.rotate(req.refreshToken, client)
        return response(user, session)
    }

    private fun response(user: UserEntity, session: IssuedSession): AuthResponse {
        val username = requireNotNull(user.email ?: user.phone)
        val access = jwtService.generateAccessToken(user.id, username, user.role.name, session.sessionId)
        return AuthResponse(access, session.refreshToken, UserMapper.toResponse(user))
    }

    @Transactional
    fun logout(req: LogoutRequest) {
        refreshTokenService.revoke(req.refreshToken)
    }

    @Transactional
    fun logoutAll(userId: Long) {
        refreshTokenService.revokeAllForUser(userId)
    }

    @Transactional
    fun forgotPassword(req: ForgotPasswordRequest) {
        if (req.email == null && req.mobile == null) {
            throw InvalidCredentialsException("Email or mobile is required")
        }

        val user = if (req.email != null) {
            userRepository.findByEmail(req.email) ?: throw UserNotFoundException(req.email)
        } else {
            userRepository.findByPhone(req.mobile!!) ?: throw UserNotFoundException(req.mobile)
        }

        if (user.phone != null) {
            val otp = generateOtp()
            user.otpCode = otp
            user.otpExpiry = OffsetDateTime.now().plusMinutes(5) // OTP valid for 5 minutes
            userRepository.save(user)
            smsService.sendSms(user.phone!!, "Your OTP code for password reset is: $otp")
        } else {
            val token = UUID.randomUUID().toString()
            user.resetPasswordToken = token
            user.resetPasswordTokenExpiry = OffsetDateTime.now().plusHours(1) // Token valid for 1 hour
            userRepository.save(user)

            val resetLink = "${frontendUrl.trimEnd('/')}/reset-password?token=$token"
            val message = "To reset your password, click the link: $resetLink"
            emailService.sendSimpleMessage(user.email!!, "Password Reset Request", message)
        }
    }

    @Transactional
    fun resetPassword(req: ResetPasswordRequest) {
        val user = userRepository.findByResetPasswordToken(req.token)
            .orElseThrow { InvalidTokenException("Invalid token") }

        if (user.resetPasswordTokenExpiry?.isBefore(OffsetDateTime.now()) == true) {
            throw InvalidTokenException("Token has expired")
        }

        user.passwordHash = passwordEncoder.encode(req.newPassword).toString()
        user.resetPasswordToken = null
        user.resetPasswordTokenExpiry = null
        userRepository.save(user)
    }

    @Transactional
    fun resetPasswordWithOtp(req: ResetPasswordWithOtpRequest) {
        val user = userRepository.findByPhone(req.mobile) ?: throw UserNotFoundException(req.mobile)

        if (user.otpCode != req.otpCode || user.otpExpiry?.isBefore(OffsetDateTime.now()) == true) {
            throw InvalidOtpException()
        }

        user.passwordHash = passwordEncoder.encode(req.newPassword).toString()
        user.otpCode = null
        user.otpExpiry = null
        userRepository.save(user)
    }

    private fun generateOtp(): String {
        // 6-digit random OTP (100000..999999)
        return (100000 + otpRandom.nextInt(900000)).toString()
    }
}
