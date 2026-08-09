package kakeibo.contexts.imports.mail.domain.run;

/** Durable processing states for one explicitly requested mail import run. */
public enum RunStatus {
  QUEUED,
  RUNNING,
  SUCCEEDED,
  PARTIAL,
  FAILED_RETRYABLE,
  FAILED_PERMANENT,
  TIMED_OUT
}
