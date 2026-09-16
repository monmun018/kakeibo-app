package kakeibo.contexts.imports.mail.application.port;

import java.util.List;

/** Sanitized transport evidence used by providers before body parsing. */
public record HeaderAuthenticationEvidence(
    String normalizedFrom,
    List<String> headerNames,
    String outerDkimDomain,
    boolean outerDkimPass,
    boolean dmarcPass,
    boolean dmarcAligned,
    boolean identityAmbiguous) {}
