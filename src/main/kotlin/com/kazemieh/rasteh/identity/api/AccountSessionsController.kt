package com.kazemieh.rasteh.identity.api

import com.kazemieh.rasteh.identity.application.RefreshTokenService
import com.kazemieh.rasteh.shared.security.UserPrincipal
import com.kazemieh.rasteh.shared.security.jwt.SESSION_ID_ATTRIBUTE
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import com.kazemieh.rasteh.shared.error.UnauthorizedException
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/auth/sessions")
class AccountSessionsController(private val sessions: RefreshTokenService) {
    @GetMapping
    fun list(@AuthenticationPrincipal principal: UserPrincipal, request: HttpServletRequest) =
        ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(sessions.list(principal.id, currentSession(request)))

    @DeleteMapping("/{id}")
    fun revoke(
        @AuthenticationPrincipal principal: UserPrincipal, @PathVariable id: UUID, request: HttpServletRequest,
    ): ResponseEntity<Void> {
        currentSession(request)
        sessions.revokeSession(principal.id, id)
        return ResponseEntity.noContent().build()
    }

    private fun currentSession(request: HttpServletRequest): UUID =
        request.getAttribute(SESSION_ID_ATTRIBUTE) as? UUID ?: throw UnauthorizedException("Refresh the account session", "SESSION_REFRESH_REQUIRED")
}
