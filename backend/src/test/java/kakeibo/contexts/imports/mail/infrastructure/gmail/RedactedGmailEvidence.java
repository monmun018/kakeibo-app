package kakeibo.contexts.imports.mail.infrastructure.gmail;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable external-gate evidence that deliberately cannot retain a Gmail message body, address,
 * token, redirect URI, or query string.
 */
record RedactedGmailEvidence(
        String scenario,
        GateStatus status,
        String messageIdHash,
        List<String> headerNames,
        String dkimDomain,
        boolean dkimPass,
        boolean dmarcPass,
        String redirectHost,
        List<RedactedGateSubresult> subresults) {
    private static final Set<String> ALLOWED_HEADERS =
            Set.of("authentication-results", "delivered-to", "from");

    RedactedGmailEvidence {
        headerNames = List.copyOf(headerNames);
        subresults = List.copyOf(subresults);
    }

    /**
     * Converts ephemeral operator observations to a value safe to persist in an acceptance report.
     */
    static RedactedGmailEvidence record(
            String scenario,
            GateStatus status,
            String messageId,
            List<String> observedHeaderNames,
            String dkimDomain,
            boolean dkimPass,
            boolean dmarcPass,
            String redirectUri,
            List<RedactedGateSubresult> subresults) {
        return new RedactedGmailEvidence(
                scenario,
                status,
                sha256(messageId),
                normalizedAllowedHeaders(observedHeaderNames),
                normalizeDomain(dkimDomain),
                dkimPass,
                dmarcPass,
                hostOnly(redirectUri),
                subresults);
    }

    static String sha256(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static List<String> normalizedAllowedHeaders(List<String> names) {
        return names.stream()
                .filter(Objects::nonNull)
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .filter(ALLOWED_HEADERS::contains)
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    private static String normalizeDomain(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String hostOnly(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return URI.create(value).getHost();
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
