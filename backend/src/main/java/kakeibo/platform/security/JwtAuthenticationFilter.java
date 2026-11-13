package kakeibo.platform.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import kakeibo.platform.observability.RequestCorrelationFilter;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Servlet filter authenticating bearer JWT access tokens and populating Spring Security and MDC context. */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    /** Creates the filter using {@code jwtService} to verify bearer access tokens. */
    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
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
                request.setAttribute(RequestCorrelationFilter.ATTR_AUTH_USER_ID, userId.toString());
                request.setAttribute(RequestCorrelationFilter.ATTR_AUTH_EMAIL, email);
                request.setAttribute(RequestCorrelationFilter.ATTR_AUTH_ROLE, role);
                request.setAttribute(RequestCorrelationFilter.ATTR_AUTH_JWT_ISSUER, claims.getIssuer());
                request.setAttribute(
                        RequestCorrelationFilter.ATTR_AUTH_JWT_TYPE, claims.get("type", String.class));
                MDC.put("authStatus", "authenticated");
                MDC.put("authUserId", userId.toString());
                MDC.put("authRole", role);
                if (claims.get("type", String.class) != null) {
                    MDC.put("authJwtType", claims.get("type", String.class));
                }
                UserPrincipal principal = new UserPrincipal(userId, email, role);
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                principal,
                                null,
                                List.of(
                                        new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                                "ROLE_" + role)));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (Exception ex) {
                request.setAttribute(
                        RequestCorrelationFilter.ATTR_AUTH_FAILURE_REASON, ex.getClass().getSimpleName());
                MDC.put("authStatus", "invalid_token");
                MDC.put("authFailureReason", ex.getClass().getSimpleName());
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }
}
