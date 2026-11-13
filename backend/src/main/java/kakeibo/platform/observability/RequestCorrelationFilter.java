package kakeibo.platform.observability;

import com.sun.management.OperatingSystemMXBean;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.Locale;
import kakeibo.platform.id.UuidGenerator;
import org.slf4j.Logger;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Assigns per-request correlation identifiers to MDC and response headers and logs slow or failed
 * HTTP requests with optional runtime resource snapshots.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestCorrelationFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String ATTR_REQUEST_ID = "kakeibo.requestId";
    public static final String ATTR_AUTH_USER_ID = "kakeibo.auth.userId";
    public static final String ATTR_AUTH_EMAIL = "kakeibo.auth.email";
    public static final String ATTR_AUTH_ROLE = "kakeibo.auth.role";
    public static final String ATTR_AUTH_JWT_ISSUER = "kakeibo.auth.jwtIssuer";
    public static final String ATTR_AUTH_JWT_TYPE = "kakeibo.auth.jwtType";
    public static final String ATTR_AUTH_FAILURE_REASON = "kakeibo.auth.failureReason";
    private static final String MDC_REQUEST_ID = "requestId";
    private static final String MDC_HTTP_METHOD = "httpMethod";
    private static final String MDC_HTTP_PATH = "httpPath";
    private static final String MDC_AUTH_STATUS = "authStatus";
    private static final String MDC_AUTH_USER_ID = "authUserId";
    private static final String MDC_AUTH_ROLE = "authRole";
    private static final String MDC_AUTH_JWT_TYPE = "authJwtType";
    private static final String MDC_AUTH_FAILURE_REASON = "authFailureReason";
    private static final Logger log =
            org.slf4j.LoggerFactory.getLogger(RequestCorrelationFilter.class);
    private static final OperatingSystemMXBean OS_BEAN =
            ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
    private final HttpObservabilityProperties properties;

    /** Creates the filter using the supplied HTTP observability logging settings. */
    public RequestCorrelationFilter(HttpObservabilityProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        long startedAtNanos = System.nanoTime();
        String requestId = normalizeRequestId(request.getHeader(REQUEST_ID_HEADER));
        if (requestId == null) {
            requestId = UuidGenerator.nextUuid().toString();
        }

        response.setHeader(REQUEST_ID_HEADER, requestId);
        request.setAttribute(ATTR_REQUEST_ID, requestId);
        MDC.put(MDC_REQUEST_ID, requestId);
        MDC.put(MDC_HTTP_METHOD, request.getMethod());
        MDC.put(MDC_HTTP_PATH, request.getRequestURI());
        MDC.put(MDC_AUTH_STATUS, "anonymous");

        try {
            filterChain.doFilter(request, response);
        } finally {
            if (properties.isCompletionLogEnabled() && shouldLog(request)) {
                logRequestCompletion(request, response, startedAtNanos);
            }
            MDC.remove(MDC_REQUEST_ID);
            MDC.remove(MDC_HTTP_METHOD);
            MDC.remove(MDC_HTTP_PATH);
            MDC.remove(MDC_AUTH_STATUS);
            MDC.remove(MDC_AUTH_USER_ID);
            MDC.remove(MDC_AUTH_ROLE);
            MDC.remove(MDC_AUTH_JWT_TYPE);
            MDC.remove(MDC_AUTH_FAILURE_REASON);
        }
    }

    private void logRequestCompletion(
            HttpServletRequest request, HttpServletResponse response, long startedAtNanos) {
        long durationMs = (System.nanoTime() - startedAtNanos) / 1_000_000L;
        boolean slowRequest = durationMs >= properties.getSlowRequestThresholdMs();
        String outcome = outcome(response.getStatus());
        String userId = valueOrDash(request.getAttribute(ATTR_AUTH_USER_ID));
        String authStatus = valueOrDash(MDC.get(MDC_AUTH_STATUS));
        String authRole = valueOrDash(request.getAttribute(ATTR_AUTH_ROLE));
        String jwtType = valueOrDash(request.getAttribute(ATTR_AUTH_JWT_TYPE));
        String authFailure = valueOrDash(request.getAttribute(ATTR_AUTH_FAILURE_REASON));

        if (properties.isIncludeResourceSnapshot()) {
            if (response.getStatus() >= 500) {
                log.error(
                        "HTTP {} {} -> {} {}ms outcome={} auth={} user={} role={} jwt={} failure={} ip={} ua=\"{}\" heap={}MiB/{}MiB cpu=sys:{} proc:{}",
                        request.getMethod(),
                        request.getRequestURI(),
                        response.getStatus(),
                        durationMs,
                        outcome,
                        authStatus,
                        userId,
                        authRole,
                        jwtType,
                        authFailure,
                        resolveClientIp(request),
                        abbreviate(request.getHeader("User-Agent"), 120),
                        usedHeapMb(),
                        committedHeapMb(),
                        cpuLoad(OS_BEAN != null ? OS_BEAN.getCpuLoad() : -1d),
                        cpuLoad(OS_BEAN != null ? OS_BEAN.getProcessCpuLoad() : -1d));
                return;
            }
            if (slowRequest) {
                log.warn(
                        "HTTP {} {} -> {} {}ms outcome={} auth={} user={} role={} jwt={} ip={} ua=\"{}\" heap={}MiB/{}MiB cpu=sys:{} proc:{}",
                        request.getMethod(),
                        request.getRequestURI(),
                        response.getStatus(),
                        durationMs,
                        outcome,
                        authStatus,
                        userId,
                        authRole,
                        jwtType,
                        resolveClientIp(request),
                        abbreviate(request.getHeader("User-Agent"), 120),
                        usedHeapMb(),
                        committedHeapMb(),
                        cpuLoad(OS_BEAN != null ? OS_BEAN.getCpuLoad() : -1d),
                        cpuLoad(OS_BEAN != null ? OS_BEAN.getProcessCpuLoad() : -1d));
                return;
            }
        }

        log.info(
                "HTTP {} {} -> {} {}ms outcome={} auth={} user={} role={} jwt={} ip={} ua=\"{}\"",
                request.getMethod(),
                request.getRequestURI(),
                response.getStatus(),
                durationMs,
                outcome,
                authStatus,
                userId,
                authRole,
                jwtType,
                resolveClientIp(request),
                abbreviate(request.getHeader("User-Agent"), 120));
    }

    private String normalizeRequestId(String raw) {
        if (raw == null) {
            return null;
        }
        String normalized = raw.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-Ip");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    private String abbreviate(String value, int maxLen) {
        if (value == null) {
            return "-";
        }
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            return "-";
        }
        return normalized.length() <= maxLen ? normalized : normalized.substring(0, maxLen);
    }

    private boolean shouldLog(HttpServletRequest request) {
        String path = request.getRequestURI();
        for (String prefix : properties.getSkipPathPrefixes()) {
            if (prefix != null && !prefix.isBlank() && path.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }

    private String outcome(int status) {
        if (status >= 500) {
            return "server_error";
        }
        if (status >= 400) {
            return "client_error";
        }
        if (status >= 300) {
            return "redirect";
        }
        return "success";
    }

    private String valueOrDash(Object value) {
        return value == null ? "-" : value.toString();
    }

    private long usedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
    }

    private long committedHeapMb() {
        return Runtime.getRuntime().totalMemory() / (1024 * 1024);
    }

    private String cpuLoad(double value) {
        if (value < 0d) {
            return "n/a";
        }
        return String.format(Locale.ROOT, "%.3f", value);
    }
}
