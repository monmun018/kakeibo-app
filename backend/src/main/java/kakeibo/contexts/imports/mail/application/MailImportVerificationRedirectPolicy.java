package kakeibo.contexts.imports.mail.application;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;

/** Defines the narrow external URI contract for Gmail forwarding verification links. */
public final class MailImportVerificationRedirectPolicy {

  private static final Set<String> DANGEROUS_REDIRECT_PARAMETERS =
      Set.of(
          "continue",
          "destination",
          "next",
          "redirect",
          "redirect_uri",
          "return",
          "return_url",
          "url");
  private final Set<String> allowedHosts;

  public MailImportVerificationRedirectPolicy(Collection<String> allowedHosts) {
    this.allowedHosts =
        allowedHosts.stream()
            .map(this::normalizeHost)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
  }

  /** Returns whether the URI has the trusted host and unambiguous non-redirecting shape. */
  public boolean allows(URI uri) {
    if (uri == null
        || !"https".equalsIgnoreCase(uri.getScheme())
        || uri.getRawUserInfo() != null
        || uri.getHost() == null
        || uri.getPort() != -1
        || !uri.getRawAuthority().equalsIgnoreCase(uri.getHost())
        || (uri.getRawPath() != null && uri.getRawPath().contains("%"))
        || !allowedHosts.contains(normalizeHost(uri.getHost()))) return false;
    return hasNoDangerousRedirectParameter(uri.getRawQuery());
  }

  private boolean hasNoDangerousRedirectParameter(String rawQuery) {
    if (rawQuery == null || rawQuery.isEmpty()) return true;
    for (String parameter : rawQuery.split("&", -1)) {
      String rawName =
          parameter.substring(
              0, parameter.indexOf('=') >= 0 ? parameter.indexOf('=') : parameter.length());
      try {
        if (DANGEROUS_REDIRECT_PARAMETERS.contains(
            URLDecoder.decode(rawName, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT)))
          return false;
      } catch (IllegalArgumentException ex) {
        return false;
      }
    }
    return true;
  }

  private String normalizeHost(String host) {
    return host.trim().toLowerCase(Locale.ROOT);
  }
}
