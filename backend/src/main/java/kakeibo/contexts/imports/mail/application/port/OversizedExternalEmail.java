package kakeibo.contexts.imports.mail.application.port;

import java.util.Objects;

/**
 * Marks a raw message rejected at the transport boundary before its body is decoded or retained.
 */
public record OversizedExternalEmail(String externalMessageId) implements ExternalEmailFetchResult {
    /**
     * Validates that the rejected message carries a non-null external message identifier.
     *
     * @throws NullPointerException when {@code externalMessageId} is {@code null}
     */
    public OversizedExternalEmail {
        Objects.requireNonNull(externalMessageId, "externalMessageId is required");
    }
}
