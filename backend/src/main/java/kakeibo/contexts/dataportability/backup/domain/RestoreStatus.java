package kakeibo.contexts.dataportability.backup.domain;

/** Lifecycle status for a data restore session. */
public enum RestoreStatus {
  UPLOADED,
  VALIDATED,
  COMMITTED,
  FAILED,
  EXPIRED
}
