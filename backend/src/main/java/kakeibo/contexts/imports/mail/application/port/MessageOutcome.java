package kakeibo.contexts.imports.mail.application.port;

/** Auditable per-message outcomes approved for Mail Import processing. */
public enum MessageOutcome {
  CANDIDATE_CREATED,
  DUPLICATE_MESSAGE,
  EXISTING_PENDING,
  EXISTING_DEFERRED,
  DUPLICATE_CONFIRMED,
  DISCARDED_RECENTLY,
  AUTHENTICITY_FAILED,
  UNSUPPORTED_PROVIDER,
  UNSUPPORTED_MESSAGE_TYPE,
  PARSE_FAILED,
  ROUTING_FAILED,
  MESSAGE_TOO_LARGE,
  FAILED_RETRYABLE
}
