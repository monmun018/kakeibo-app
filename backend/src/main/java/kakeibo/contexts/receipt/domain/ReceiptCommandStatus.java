package kakeibo.contexts.receipt.domain;

/** Execution status of an idempotent receipt mutation command. */
public enum ReceiptCommandStatus {
  STARTED,
  SUCCEEDED,
  FAILED
}
