package kakeibo.contexts.identity.auth.domain;

import java.util.Locale;

/** Resolves a display-only browser/OS label from an HTTP User-Agent or caller-supplied hint. */
public final class BrowserLabelResolver {

    private static final int MAX_LABEL_LENGTH = 120;
    private static final String DEFAULT_LABEL = "Unknown browser";

    private BrowserLabelResolver() {}

    /** Produces a sanitized, bounded browser label strictly for session-list display. */
    public static String resolve(String suppliedLabel, String userAgent) {
        if (suppliedLabel != null && !suppliedLabel.isBlank()) {
            return sanitize(suppliedLabel);
        }
        if (userAgent == null || userAgent.isBlank()) {
            return DEFAULT_LABEL;
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        String browser = detectBrowser(ua);
        String os = detectOs(ua);
        String combined = os == null ? browser : browser + " on " + os;
        return sanitize(combined);
    }

    private static String detectBrowser(String ua) {
        if (ua.contains("edg/") || ua.contains("edge/")) {
            return "Edge";
        }
        if (ua.contains("opr/") || ua.contains("opera")) {
            return "Opera";
        }
        if (ua.contains("firefox/") || ua.contains("fxios/")) {
            return "Firefox";
        }
        if (ua.contains("chrome/") || ua.contains("crios/")) {
            return "Chrome";
        }
        if (ua.contains("safari/")) {
            return "Safari";
        }
        return "Browser";
    }

    private static String detectOs(String ua) {
        if (ua.contains("iphone") || ua.contains("ipad") || ua.contains("ios")) {
            return "iOS";
        }
        if (ua.contains("android")) {
            return "Android";
        }
        if (ua.contains("mac os x") || ua.contains("macintosh")) {
            return "macOS";
        }
        if (ua.contains("windows")) {
            return "Windows";
        }
        if (ua.contains("linux")) {
            return "Linux";
        }
        return null;
    }

    private static String sanitize(String raw) {
        StringBuilder cleaned = new StringBuilder(Math.min(raw.length(), MAX_LABEL_LENGTH));
        for (int i = 0; i < raw.length() && cleaned.length() < MAX_LABEL_LENGTH; i++) {
            char ch = raw.charAt(i);
            if (!Character.isISOControl(ch)) {
                cleaned.append(ch);
            }
        }
        String result = cleaned.toString().trim();
        return result.isEmpty() ? DEFAULT_LABEL : result;
    }
}
