package com.algoforge.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Stateless Spring Security configuration using JWT Bearer tokens and database-backed RBAC
 * method/endpoint enforcement. Filter-level 401/403 responses delegate to {@link HandlerExceptionResolver}
 * so all JSON error responses adhere strictly to {@code ApiErrorResponse}.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
        HttpSecurity http,
        JwtAuthenticationFilter jwtAuthenticationFilter,
        WebSocketNotificationProperties webSocketNotificationProperties,
        @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver
    ) throws Exception {
        AuthenticationEntryPoint entryPoint =
            (request, response, authException) ->
                exceptionResolver.resolveException(request, response, null, authException);
        AccessDeniedHandler deniedHandler =
            (request, response, accessDeniedException) ->
                exceptionResolver.resolveException(request, response, null, accessDeniedException);

        jwtAuthenticationFilter.setAuthenticationEntryPoint(entryPoint);

        http
            // Stateless Bearer JWT API (no browser session cookies); CSRF disabled intentionally.
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(entryPoint)
                .accessDeniedHandler(deniedHandler)
            )
            .authorizeHttpRequests(auth -> {
                auth
                    .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                    .requestMatchers(HttpMethod.POST,
                        "/api/v1/auth/register",
                        "/api/v1/auth/login",
                        "/api/v1/auth/refresh"
                    ).permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/strategies/**").hasAuthority("STRATEGY_READ")
                    .requestMatchers(HttpMethod.GET, "/api/v1/research/**").hasAuthority("RESEARCH_READ")
                    .requestMatchers("/api/v1/research/**").hasAuthority("RESEARCH_EXECUTE")
                    .requestMatchers(HttpMethod.GET, "/api/v1/backtesting/**").hasAuthority("RESEARCH_READ")
                    .requestMatchers("/api/v1/backtesting/**").hasAuthority("RESEARCH_EXECUTE")
                    .requestMatchers(HttpMethod.GET, "/api/v1/strategy-validation/**").hasAuthority("RESEARCH_READ")
                    .requestMatchers(HttpMethod.POST, "/api/v1/strategy-validation/runs/*/review").hasAuthority("STRATEGY_VALIDATION_REVIEW")
                    .requestMatchers(HttpMethod.POST, "/api/v1/strategy-validation/runs/*/suspend").hasAnyAuthority("STRATEGY_VALIDATION_REVIEW", "KILL_SWITCH_TRIGGER")
                    .requestMatchers("/api/v1/strategy-validation/**").hasAuthority("RESEARCH_EXECUTE")
                    .requestMatchers(HttpMethod.GET, "/api/v1/portfolios/**").hasAuthority("PORTFOLIO_READ")
                    .requestMatchers(HttpMethod.GET, "/api/v1/risk/**").hasAuthority("RISK_READ")
                    .requestMatchers(HttpMethod.GET, "/api/v1/paper/**").hasAuthority("PAPER_READ")
                    .requestMatchers("/api/v1/admin/users/**").hasAuthority("USER_MANAGE")
                    .requestMatchers("/api/v1/admin/rbac/**").hasAuthority("USER_READ")
                    .requestMatchers(HttpMethod.GET, "/api/v1/notifications/**").hasAuthority("NOTIFICATION_READ")
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/notifications/**").hasAuthority("NOTIFICATION_MANAGE")
                    .requestMatchers(HttpMethod.PUT, "/api/v1/notifications/**").hasAuthority("NOTIFICATION_MANAGE")
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/notifications/**").hasAuthority("NOTIFICATION_MANAGE")
                    .requestMatchers("/api/v1/notifications/**").hasAuthority("NOTIFICATION_MANAGE")
                    .requestMatchers(HttpMethod.GET, "/api/v1/audit/**").hasAuthority("AUDIT_READ")
                    .requestMatchers("/api/v1/audit/**").hasAuthority("AUDIT_READ")
                    .requestMatchers(HttpMethod.GET, "/api/v1/monitoring/**").hasAuthority("SYSTEM_MONITOR_READ")
                    .requestMatchers("/api/v1/monitoring/**").hasAuthority("SYSTEM_MONITOR_READ")
                    .requestMatchers(HttpMethod.GET, "/api/v1/market-data/**").hasAuthority("MARKET_DATA_READ")
                    .requestMatchers("/api/v1/market-data/**").hasAuthority("MARKET_DATA_MANAGE");
                if (webSocketNotificationProperties.isEnabled()) {
                    String wsEndpoint = webSocketNotificationProperties.getEndpoint();
                    // HTTP upgrade enforces origin & WebSocket upgrade headers; STOMP CONNECT strictly validates JWT + NOTIFICATION_READ.
                    auth.requestMatchers(wsEndpoint, wsEndpoint + "/**").permitAll();
                }
                auth.anyRequest().authenticated();
            })
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
