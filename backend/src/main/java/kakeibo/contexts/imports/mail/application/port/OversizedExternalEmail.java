package kakeibo.contexts.imports.mail.application.port;

import java.util.Objects;

/**
 * Marks a raw message rejected at the transport boundary before its body is decoded or retained.
 */
public record OversizedExternalEmail(String externalMessageId) implements ExternalEmailFetchResult {
  public OversizedExternalEmail {
    Objects.requireNonNull(externalMessageId, "externalMessageId is required");
  }
}
