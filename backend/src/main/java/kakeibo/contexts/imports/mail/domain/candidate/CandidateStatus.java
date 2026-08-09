package kakeibo.contexts.imports.mail.domain.candidate;

/** Review lifecycle states for a parsed Mail Import transaction candidate. */
public enum CandidateStatus {
  PENDING_REVIEW,
  DEFERRED,
  CONFIRMED,
  DISCARDED
}
