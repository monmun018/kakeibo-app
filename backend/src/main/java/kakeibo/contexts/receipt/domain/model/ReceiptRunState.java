package kakeibo.contexts.receipt.domain.model;

/** Execution states for an async receipt processing run. */
public enum ReceiptRunState {
  QUEUED,
  RUNNING,
  SUCCEEDED,
  FAILED,
  TIMED_OUT,
  CANCELLED
}
