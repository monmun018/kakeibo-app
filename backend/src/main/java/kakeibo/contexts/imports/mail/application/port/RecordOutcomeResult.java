package kakeibo.contexts.imports.mail.application.port;

/**
 * Describes whether a fenced message outcome created new provider state, duplicated it, or lost its
 * lease.
 */
public enum RecordOutcomeResult {
  /**
   * A new message outcome was recorded, including a newly persisted parsed candidate when supplied.
   */
  CREATED,

  /** The message or provider event had already been recorded, so no new candidate was persisted. */
  DUPLICATE,

  /** The worker lease no longer matched the run, so processing must stop without further writes. */
  STALE_FENCE
}
