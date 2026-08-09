package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.List;

/** Metadata inspected before a raw message is fetched or parsed. */
public record ExternalEmailMetadata(
    String externalMessageId,
    OffsetDateTime internalDate,
    List<String> normalizedDeliveryRecipients,
    long rawSizeBytes,
    HeaderAuthenticationEvidence authenticationEvidence) {}
