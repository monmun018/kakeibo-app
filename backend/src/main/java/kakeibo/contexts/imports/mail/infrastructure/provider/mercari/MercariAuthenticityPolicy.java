package kakeibo.contexts.imports.mail.infrastructure.provider.mercari;

import java.util.Locale;
import java.util.Set;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.HeaderAuthenticationEvidence;

/** Defines the non-negotiable sender authentication evidence for Mercari notifications. */
public final class MercariAuthenticityPolicy {
    private static final Set<String> ALLOWED_FROM =
            Set.of("notice@mercari.jp", "info@mercari.jp", "noreply@mercari.jp", "no-reply@mercari.jp");

    /** Returns whether the normalized From address identifies Mercari without inspecting its body. */
    public boolean hasAllowedFrom(ExternalEmail email) {
        if (email == null || email.authenticationEvidence() == null) return false;
        return ALLOWED_FROM.contains(normalize(email.authenticationEvidence().normalizedFrom()));
    }

    /**
     * Returns whether provider identity is authenticated by the outer DKIM and aligned DMARC evidence
     * required before parsing. SPF, ARC and similarly named headers are intentionally not considered
     * substitutes.
     */
    public boolean isTrusted(ExternalEmail email) {
        if (!hasAllowedFrom(email)) return false;
        HeaderAuthenticationEvidence evidence = email.authenticationEvidence();
        return evidence.outerDkimPass()
                && "mercari.jp".equals(normalizeDomain(evidence.outerDkimDomain()))
                && evidence.dmarcPass()
                && evidence.dmarcAligned()
                && !evidence.identityAmbiguous();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeDomain(String value) {
        return normalize(value).replaceFirst("^@", "");
    }
}
