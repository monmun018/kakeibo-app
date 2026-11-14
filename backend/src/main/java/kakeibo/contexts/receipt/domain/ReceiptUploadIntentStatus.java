package kakeibo.contexts.receipt.domain;

/** Status of a direct-to-storage presigned upload intent. */
public enum ReceiptUploadIntentStatus {
  PENDING,
  COMPLETED,
  EXPIRED,
  FAILED
}
