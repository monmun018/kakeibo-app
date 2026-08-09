package kakeibo.contexts.imports.mail.application.port;

import java.util.List;

/** Inward boundary for searching and reading bounded batches from the central mailbox. */
public interface EmailInboxPort {
  /** Searches a single page of messages matching the supplied alias and fixed window. */
  EmailPage search(EmailSearchRequest request);

  /** Loads pre-parse metadata for a bounded batch of external messages. */
  List<ExternalEmailMetadata> getMetadataBatch(List<String> externalMessageIds);

  /** Loads decoded raw content for a bounded batch that passed metadata checks. */
  List<ExternalEmail> getRawMessageBatch(List<String> externalMessageIds);
}
