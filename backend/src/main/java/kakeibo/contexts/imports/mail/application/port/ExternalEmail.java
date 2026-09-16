package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.List;

/** Decoded, bounded email data that deliberately excludes mailbox SDK types. */
public record ExternalEmail(
    String externalMessageId,
    OffsetDateTime internalDate,
    List<String> normalizedDeliveryRecipients,
    HeaderAuthenticationEvidence authenticationEvidence,
    String sourceMessageFingerprint,
    String subject,
    String plainText,
    String sanitizedHtmlText)
    implements ExternalEmailFetchResult {}
