package kakeibo.contexts.dataportability.csv.domain;

/** Represents the processing lifecycle state of a CSV import session. */
public enum CsvImportStatus {
  PREVIEWING,
  MAPPED,
  COMMITTED,
  EXPIRED
}
