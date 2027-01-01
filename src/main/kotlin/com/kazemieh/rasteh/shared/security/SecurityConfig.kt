package com.kazemieh.rasteh.shared.security

import com.kazemieh.rasteh.shared.security.jwt.JwtAuthFilter
import com.kazemieh.rasteh.shared.observability.RequestCorrelationFilter
import com.kazemieh.rasteh.shared.observability.LegacyApiDeprecationFilter
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpMethod
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.web.csrf.CookieCsrfTokenRepository
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler
import org.springframework.security.web.csrf.CsrfTokenRequestHandler
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler
import java.util.function.Supplier
import org.springframework.security.web.util.matcher.RequestMatcher
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

@Configuration
@EnableMethodSecurity
class SecurityConfig(
    private val jwtAuthFilter: JwtAuthFilter,
    private val requestCorrelationFilter: RequestCorrelationFilter,
    private val legacyApiDeprecationFilter: LegacyApiDeprecationFilter,
    private val entryPoint: RestAuthEntryPoint,
    private val deniedHandler: RestAccessDeniedHandler,
    private val webSessionProperties: WebSessionProperties,
    // منشأهای مجازِ اضافی برای CORS از پیکربندی (کاما-جدا)؛ برای محیط‌های موقتِ
    // تونل (مثلِ ورک‌فلوی serve-live) استفاده می‌شود بی‌آنکه کد تغییر کند.
    @Value("\${app.cors.origins:}")
    private val extraCorsOrigins: String
) {

    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    @Bean
    fun authenticationManager(cfg: AuthenticationConfiguration): AuthenticationManager =
        cfg.authenticationManager

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val source = UrlBasedCorsConfigurationSource()
        val config = CorsConfiguration()

        config.allowCredentials = true

        // دامنه‌های مجاز شما + منشأهای اضافیِ پیکربندی‌شده (APP_CORS_ORIGINS)
        val baseOrigins = listOf("http://localhost:8081")
        val extraOrigins = extraCorsOrigins.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        // از allowedOriginPatterns استفاده می‌کنیم چون با allowCredentials=true هم «*» و هم
        // دامنه‌های مشخص (مثلِ تونل‌های موقتِ کلودفلر) را به‌درستی می‌پذیرد؛ allowedOrigins با
        // credentials نمی‌تواند «*» را قبول کند و مرورگر پاسخ را بلاک می‌کرد (لودینگِ بی‌پایان).
        config.allowedOriginPatterns = (baseOrigins + extraOrigins).distinct()

        config.allowedHeaders = listOf("*")
        config.allowedMethods = listOf("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH")
        config.exposedHeaders = listOf("Authorization")

        source.registerCorsConfiguration("/**", config)
        return source
    }

    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        http
            .cors { it.configurationSource(corsConfigurationSource()) }

            .csrf {
                it.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                it.csrfTokenRequestHandler(WebCsrfRequestHandler())
                it.requireCsrfProtectionMatcher(webCookieUnsafeRequestMatcher())
            }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .headers { it.frameOptions { frame -> frame.disable() } }
            .exceptionHandling {
                it.authenticationEntryPoint(entryPoint)
                it.accessDeniedHandler(deniedHandler)
            }
            .authorizeHttpRequests {
                it.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                it.requestMatchers("/api/auth/sessions", "/api/auth/sessions/**", "/api/auth/logout-all").authenticated()
                it.requestMatchers(HttpMethod.POST,
                    "/api/auth/register", "/api/auth/login", "/api/auth/send-login-otp",
                    "/api/auth/login-with-otp", "/api/auth/refresh", "/api/auth/logout",
                    "/api/auth/forgot-password", "/api/auth/reset-password", "/api/auth/reset-password-with-otp",
                ).permitAll()
                it.requestMatchers("/web/auth/**").permitAll()
                // مسیرهای مدیریتی هرگز صرفاً با داشتن یک توکن کاربر قابل دسترسی نیستند.
                // annotationهای متد، محدودیت‌های دقیق‌تر هر endpoint را اعمال می‌کنند.
                it.requestMatchers("/api/admin/**").hasAnyRole("ADMIN", "SUPERADMIN")
                // Mutation namespaces are explicit allow-lists. Resource checks in their services
                // decide the concrete shop/assignment; unauthorised deep links expose no payload.
                it.requestMatchers("/api/agent/**").authenticated()
                it.requestMatchers(HttpMethod.POST, "/api/shops/*/memberships/**").authenticated()
                it.requestMatchers(HttpMethod.DELETE, "/api/shops/*/memberships/**").authenticated()
                // فروشگاه‌هایِ خودم — احرازشده (باید قبل از permitAll عمومیِ شاپ باشد)
                it.requestMatchers(HttpMethod.GET, "/api/shops/mine").authenticated()
                it.requestMatchers(HttpMethod.GET, "/api/payment/callback").permitAll()
                // Machine-to-machine endpoints authenticated via HMAC signature / per-shop API key hash
                it.requestMatchers(
                    HttpMethod.POST,
                    "/api/v1/webhooks/courier/*",
                    "/api/v1/shops/*/feed-push",
                ).permitAll()
                // مرورِ عمومیِ راسته/محل/شهر و نمای فروشگاه — بدونِ احراز
                it.requestMatchers(
                    HttpMethod.GET,
                    "/api/cities/**",
                    "/api/rastehs/**",
                    "/api/locations/**",
                    "/api/shops/*",
                    "/api/reviews/**",
                    "/api/product-reviews/**",
                    "/api/search/**",
                    "/api/flash/**",
                    "/api/groupbuys/**",
                    "/api/community/**",
                    "/api/events/**",
                    "/api/live/**"
                ).permitAll()
                it.requestMatchers(
                    HttpMethod.GET,
                    "/api/v1/offers/**",
                    "/api/v1/products/*/offers/compare",
                    "/api/v1/products/*/price-history",
                    "/api/v1/local-services/catalog",
                    "/api/v1/shops/*/storefront",
                    "/api/v1/shops/*/trust-card",
                    "/api/v1/shops/*/delivery-quote",
                    "/api/v1/flash-deals/today",
                    "/api/v1/categories/*/specs",
                    "/api/v1/shops/*/verified-reviews",
                    "/api/v1/shops/*/qa",
                    "/api/v1/clusters/*/safe-meetup-spots",
                    "/api/v1/shops/*/checkin-offers",
                    "/api/v1/neighborhoods/cities/*/circles",
                    "/api/v1/neighborhoods/*/faves/leaderboard",
                    "/api/v1/neighborhoods/*/bulletins",
                    "/api/v1/surplus-bags/today",
                    "/api/v1/wholesale/offers/*/tiers",
                    "/api/v1/loyalty/shops/*/programs",
                    "/api/v1/indoor/clusters/*/buildings",
                    "/api/v1/indoor/buildings/*/units",
                    "/api/v1/indoor/buildings/*/offline-pack",
                    "/api/v1/local-services/specialists",
                    "/api/v1/shops/*/directory",
                    "/api/v1/feed/local",
                    "/api/v1/market-reference/**",
                    "/api/v1/search/**",
                    "/p/**",
                    "/robots.txt",
                    "/sitemap.xml",
                    "/api/products/**",
                    "/api/catalog/products/**",
                    "/api/categories/**",
                    "/api/campaigns/**",
                    "/api/banners",
                    "/api/sizes/**",
                    "/api/colors/**",
                    "/api/stories/**",
                    "/api/blogs/**",
                    "/api/swagger-ui.html",
                    "/api/swagger-ui/**",
                    "/api/v3/api-docs/**",
                    "/api/auth/*",
                    "/uploads/**"
                ).permitAll()

                it.anyRequest().authenticated()
            }
            .addFilterBefore(requestCorrelationFilter, UsernamePasswordAuthenticationFilter::class.java)
            .addFilterAfter(legacyApiDeprecationFilter, RequestCorrelationFilter::class.java)
            .addFilterAfter(jwtAuthFilter, RequestCorrelationFilter::class.java)

        return http.build()
    }

    private fun webCookieUnsafeRequestMatcher(): RequestMatcher = RequestMatcher { request ->
        request.method !in setOf("GET", "HEAD", "OPTIONS", "TRACE") &&
            request.cookies?.any {
                it.name == webSessionProperties.accessCookieName ||
                    it.name == webSessionProperties.refreshCookieName
            } == true
    }
}

private class WebCsrfRequestHandler : CsrfTokenRequestHandler {
    private val masked = XorCsrfTokenRequestAttributeHandler()
    private val header = CsrfTokenRequestAttributeHandler()

    override fun handle(request: HttpServletRequest, response: HttpServletResponse, token: Supplier<CsrfToken>) {
        masked.handle(request, response, token)
    }

    override fun resolveCsrfTokenValue(request: HttpServletRequest, token: CsrfToken): String? =
        if (request.getHeader(token.headerName) != null) header.resolveCsrfTokenValue(request, token)
        else masked.resolveCsrfTokenValue(request, token)
}
