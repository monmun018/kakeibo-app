package kakeibo.contexts.imports.mail.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;

/** Persistence boundary for locked candidate review transitions and deletion-event idempotency. */
public interface MailImportCandidateReviewStore {
  /**
   * Returns the user-owned candidate while holding the database lock for its review transaction.
   */
  Optional<LockedCandidate> findLockedByUserId(UUID userId, UUID candidateId);

  /** Persists the confirmation following the successful Ledger create in the same transaction. */
  void confirm(
      UUID candidateId,
      CandidateReviewUpdate update,
      UUID transactionId,
      long nextVersion,
      OffsetDateTime updatedAt);

  /** Persists a normal lifecycle action using the locked row and caller-validated state. */
  void transition(
      UUID candidateId,
      String status,
      String deferReason,
      OffsetDateTime discardedAt,
      long nextVersion,
      OffsetDateTime updatedAt);

  /** Updates review fields without changing the candidate lifecycle state. */
  void updateReview(UUID candidateId, CandidateReviewUpdate update, OffsetDateTime updatedAt);

  /** Returns a user-scoped candidate projection without exposing another user's record. */
  Optional<CandidateView> findByUserId(UUID userId, UUID candidateId);

  /** Returns a cursor page scoped to one authenticated user. */
  CandidatePage findPage(
      UUID userId, CandidateStatus status, CandidateCursor cursor, int limit, CandidateSort sort);

  /** Applies the conditional Ledger-deletion transition once, returning whether a row changed. */
  boolean deferForDeletedTransaction(UUID userId, UUID transactionId, OffsetDateTime updatedAt);

  /** Immutable snapshot of the fields needed to validate and bridge a locked candidate. */
  record LockedCandidate(
      UUID id,
      long version,
      String status,
      int confirmationGeneration,
      BigDecimal amount,
      LocalDate transactionDate,
      String merchant,
      UUID accountId,
      UUID categoryId,
      String note,
      String postingStatus,
      String providerTransactionId,
      String sourceMessageFingerprint) {}
}
