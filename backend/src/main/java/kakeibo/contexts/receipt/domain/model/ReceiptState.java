package kakeibo.contexts.receipt.domain.model;

/** Lifecycle states of a receipt document aggregate. */
public enum ReceiptState {
  UPLOADING,
  PROCESSING,
  REVIEW_READY,
  POSTED,
  FAILED,
  CANCELLED
}
