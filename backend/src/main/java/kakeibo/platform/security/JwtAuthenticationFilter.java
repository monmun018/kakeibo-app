package kakeibo.platform.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import kakeibo.api.error.ApiErrorResponse;
import kakeibo.platform.observability.RequestCorrelationFilter;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * Servlet filter authenticating bearer JWT access tokens, enforcing active session family status,
 * and populating Spring Security and MDC context.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final ObjectProvider<AccessTokenSessionValidator> sessionValidatorProvider;
    private final Instant legacyWithoutFamilyUntil;
    private final Clock clock;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Creates the filter using configured JWT verification and optional rollout grace window. */
    @Autowired
    public JwtAuthenticationFilter(
            JwtService jwtService,
            ObjectProvider<AccessTokenSessionValidator> sessionValidatorProvider,
            @Value("${app.security.jwt.legacy-without-family-until:}") String legacyWithoutFamilyUntil) {
        this(
                jwtService,
                sessionValidatorProvider,
                parseOptionalInstant(legacyWithoutFamilyUntil),
                Clock.systemUTC());
    }

    /** Creates a filter with explicit rollout cutoff and clock for deterministic tests. */
    public JwtAuthenticationFilter(
            JwtService jwtService,
            ObjectProvider<AccessTokenSessionValidator> sessionValidatorProvider,
            Instant legacyWithoutFamilyUntil,
            Clock clock) {
        this.jwtService = jwtService;
        this.sessionValidatorProvider = sessionValidatorProvider;
        this.legacyWithoutFamilyUntil = legacyWithoutFamilyUntil;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            try {
                Claims claims = jwtService.parseAccessClaims(token);
                UUID userId = UUID.fromString(claims.getSubject());
                String email = claims.get("email", String.class);
                String role = claims.get("role", String.class);
                String rawFamilyId = claims.get("fid", String.class);
                UUID familyId = parseFamilyId(rawFamilyId);
                Instant now = clock.instant();

                // Step 1: Enforce active family membership; legacy tokens without fid are only
                // admitted inside the finite rollout transition window.
                if (familyId != null) {
                    AccessTokenSessionValidator validator =
                            sessionValidatorProvider != null ? sessionValidatorProvider.getIfAvailable() : null;
                    if (validator == null) {
                        throw new IllegalStateException("Session validator unavailable");
                    }
                    if (!validator.isSessionActive(userId, familyId, now)) {
                        throw new SessionInactiveException();
                    }
                } else if (!isLegacyTokenAllowed(claims.getIssuedAt(), now)) {
                    throw new SessionInactiveException();
                }

                // Step 2: Populate correlation attributes, MDC, and authenticated principal.
                request.setAttribute(RequestCorrelationFilter.ATTR_AUTH_USER_ID, userId.toString());
                request.setAttribute(RequestCorrelationFilter.ATTR_AUTH_EMAIL, email);
                request.setAttribute(RequestCorrelationFilter.ATTR_AUTH_ROLE, role);
                request.setAttribute(RequestCorrelationFilter.ATTR_AUTH_JWT_ISSUER, claims.getIssuer());
                request.setAttribute(
                        RequestCorrelationFilter.ATTR_AUTH_JWT_TYPE, claims.get("type", String.class));
                MDC.put("authStatus", "authenticated");
                MDC.put("authUserId", userId.toString());
                MDC.put("authRole", role);
                if (familyId != null) {
                    MDC.put("authFamilyId", familyId.toString());
                }
                if (claims.get("type", String.class) != null) {
                    MDC.put("authJwtType", claims.get("type", String.class));
                }
                UserPrincipal principal = new UserPrincipal(userId, email, role, familyId);
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (DataAccessException ex) {
                // Fail closed on transient PostgreSQL outage while preserving the caller's BFF session
                // so the client receives a retryable 503 instead of being logged out.
                markFailure(request, "SessionStoreUnavailable");
                SecurityContextHolder.clearContext();
                writeServiceUnavailable(response);
                return;
            } catch (Exception ex) {
                markFailure(request, ex.getClass().getSimpleName());
                SecurityContextHolder.clearContext();
            }
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove("authFamilyId");
        }
    }

    private UUID parseFamilyId(String rawFamilyId) {
        if (rawFamilyId == null || rawFamilyId.isBlank()) {
            return null;
        }
        return UUID.fromString(rawFamilyId);
    }

    private boolean isLegacyTokenAllowed(Date issuedAt, Instant now) {
        if (legacyWithoutFamilyUntil == null || !now.isBefore(legacyWithoutFamilyUntil)) {
            return false;
        }
        return issuedAt == null || !issuedAt.toInstant().isAfter(legacyWithoutFamilyUntil);
    }

    private void markFailure(HttpServletRequest request, String reason) {
        request.setAttribute(RequestCorrelationFilter.ATTR_AUTH_FAILURE_REASON, reason);
        MDC.put("authStatus", "invalid_token");
        MDC.put("authFailureReason", reason);
    }

    private void writeServiceUnavailable(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        response.setContentType("application/json");
        response.setHeader(HttpHeaders.RETRY_AFTER, "1");
        objectMapper.writeValue(
                response.getOutputStream(),
                ApiErrorResponse.of(
                        "SERVICE_UNAVAILABLE", "Session verification temporarily unavailable"));
    }

    private static Instant parseOptionalInstant(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return Instant.parse(raw.trim());
    }

    private static final class SessionInactiveException extends RuntimeException {
        private SessionInactiveException() {
            super("Session family is inactive or revoked");
        }
    }
}
