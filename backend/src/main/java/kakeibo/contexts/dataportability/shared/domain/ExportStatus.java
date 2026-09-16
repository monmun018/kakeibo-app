package kakeibo.contexts.dataportability.shared.domain;

/** Represents the processing lifecycle state of an asynchronous export job. */
public enum ExportStatus {
  QUEUED,
  PROCESSING,
  COMPLETED,
  FAILED,
  EXPIRED
}
