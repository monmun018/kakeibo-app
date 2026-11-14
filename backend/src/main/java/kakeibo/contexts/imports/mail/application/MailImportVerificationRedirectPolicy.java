package kakeibo.contexts.imports.mail.application;

import java.net.URI;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;

/** Defines the external URI contract for automated Gmail forwarding confirmation. */
public final class MailImportVerificationRedirectPolicy {

    private final Set<String> allowedHosts;

    /** Creates the verification policy with strict allowed Google hosts. */
    public MailImportVerificationRedirectPolicy(Collection<String> allowedHosts) {
        this.allowedHosts =
                allowedHosts.stream()
                        .map(this::normalizeHost)
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /**
     * Returns whether the URI is a secure HTTPS request targeted at Google's verification service.
     */
    public boolean allows(URI uri) {
        if (uri == null
                || !"https".equalsIgnoreCase(uri.getScheme())
                || uri.getRawUserInfo() != null
                || uri.getHost() == null
                || (uri.getPort() != -1 && uri.getPort() != 443)
                || !allowedHosts.contains(normalizeHost(uri.getHost()))) {
            return false;
        }
        return true;
    }

    private String normalizeHost(String host) {
        return host.trim().toLowerCase(Locale.ROOT);
    }
}
