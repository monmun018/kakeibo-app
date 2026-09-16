package kakeibo.contexts.receipt.domain.model;

/** Execution status of an idempotent receipt mutation command. */
public enum ReceiptCommandStatus {
  STARTED,
  SUCCEEDED,
  FAILED
}
