package kakeibo.contexts.receipt.domain.model;

/** Processing stages inside a receipt processing run. */
public enum ReceiptRunStage {
  QUEUED,
  PREPROCESSING,
  OCR_INFERENCE,
  VLM_INFERENCE,
  STRUCTURING,
  COMPLETED,
  FAILED
}
