package com.kazemieh.rasteh.shared.security.jwt

import com.kazemieh.rasteh.identity.application.RefreshTokenService
import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.shared.security.WebSessionCookieService
import java.util.UUID
import org.springframework.security.core.userdetails.UsernameNotFoundException
import io.jsonwebtoken.JwtException
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

@Component
class JwtAuthFilter(
    private val jwtService: JwtService,
    private val userDetailsService: UserDetailsService,
    private val webSessionCookieService: WebSessionCookieService,
    private val sessions: RefreshTokenService,
) : OncePerRequestFilter() {

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val header = request.getHeader("Authorization")
        val token = header?.takeIf { it.startsWith("Bearer ") }?.removePrefix("Bearer ")?.trim()
            ?: webSessionCookieService.accessToken(request)

        if (token != null && SecurityContextHolder.getContext().authentication == null) {
            try {
                val claims = jwtService.parseClaims(token)
                if (claims["typ"]?.toString() != "access") {
                    filterChain.doFilter(request, response); return
                }

                val user = userDetailsService.loadUserByUsername(claims.subject) as? UserPrincipal
                val userId = (claims["uid"] as? Number)?.toLong()
                val sessionClaim = claims["sid"]?.toString()
                val sessionId = sessionClaim?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                if (user != null && user.isEnabled && user.id == userId &&
                    (sessionClaim == null || sessionId != null && sessions.isActive(user.id, sessionId))
                ) {
                    sessionId?.let { request.setAttribute(SESSION_ID_ATTRIBUTE, it) }
                    val auth = UsernamePasswordAuthenticationToken(user, null, user.authorities)
                    auth.details = WebAuthenticationDetailsSource().buildDetails(request)
                    SecurityContextHolder.getContext().authentication = auth
                }
            } catch (_: JwtException) {
                // The authentication entry point handles invalid credentials.
            } catch (_: UsernameNotFoundException) {
                // The account may have been removed since the token was issued.
            }
        }

        filterChain.doFilter(request, response)
    }
}


const val SESSION_ID_ATTRIBUTE = "accountSessionId"
