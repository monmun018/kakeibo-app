package kakeibo.contexts.ledger.account.domain;

/** Represents the lifecycle states of an account source document cleanup job. */
public enum AccountSourceCleanupStatus {
  PENDING,
  COMPLETED,
  FAILED
}
