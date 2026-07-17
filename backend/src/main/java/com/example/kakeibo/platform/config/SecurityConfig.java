package com.example.kakeibo.platform.config;

import com.example.kakeibo.api.error.ApiErrorResponse;
import com.example.kakeibo.platform.observability.RequestCorrelationFilter;
import com.example.kakeibo.platform.security.JwtAuthenticationFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.access.AccessDeniedHandler;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

@Configuration
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/auth/**",
                                "/internal/bff/auth/**",
                                "/health/**",
                                "/actuator/health/**",
                                "/actuator/prometheus",
                                "/receipts/*/preview/content")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            log.warn(
                                    "HTTP authentication failed method={} path={} status={} requestId={} authFailure={}",
                                    request.getMethod(),
                                    request.getRequestURI(),
                                    HttpStatus.UNAUTHORIZED.value(),
                                    request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID),
                                    request.getAttribute(RequestCorrelationFilter.ATTR_AUTH_FAILURE_REASON));
                            writeError(response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication required");
                        })
                        .accessDeniedHandler(accessDeniedHandler()))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private AccessDeniedHandler accessDeniedHandler() {
        return (request, response, accessDeniedException) -> {
            log.warn(
                    "HTTP access denied method={} path={} status={} requestId={} authUserId={} message={}",
                    request.getMethod(),
                    request.getRequestURI(),
                    HttpStatus.FORBIDDEN.value(),
                    request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID),
                    request.getAttribute(RequestCorrelationFilter.ATTR_AUTH_USER_ID),
                    accessDeniedException.getMessage());
            writeError(response, HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied");
        };
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String code, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/json");
        objectMapper.writeValue(response.getOutputStream(), ApiErrorResponse.of(code, message));
    }
}
