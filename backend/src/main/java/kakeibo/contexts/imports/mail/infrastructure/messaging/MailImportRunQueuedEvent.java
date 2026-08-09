package kakeibo.contexts.imports.mail.infrastructure.messaging;

import java.util.UUID;

/** Durable broker payload requesting one Mail Import run slice. */
public record MailImportRunQueuedEvent(UUID runId) {}
