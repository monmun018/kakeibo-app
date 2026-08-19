package kakeibo.contexts.dataportability.csv.domain;

/**
 * Strategy defining how to handle unknown account or category names encountered during CSV import.
 */
public enum UnmatchedFieldStrategy {
  /** Automatically provision missing accounts and categories with sensible defaults. */
  AUTO_CREATE,
  /** Fail individual rows with unknown fields and isolate them into a downloadable error report. */
  STRICT
}
