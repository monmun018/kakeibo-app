package kakeibo.contexts.imports.mail.domain.candidate;

import java.util.Objects;
import java.util.UUID;

/** Framework-free candidate aggregate that enforces review and Ledger-deletion transitions. */
public final class MailImportCandidate {
  private final UUID id;
  private final UUID userId;
  private CandidateStatus status = CandidateStatus.PENDING_REVIEW;
  private long version;
  private int confirmationGeneration = 1;
  private UUID activeTransactionId;
  private UUID lastConfirmedTransactionId;
  private String deferReason;

  private MailImportCandidate(UUID id, UUID userId) {
    this.id = Objects.requireNonNull(id, "id is required");
    this.userId = Objects.requireNonNull(userId, "userId is required");
  }

  /** Creates a candidate awaiting explicit user review. */
  public static MailImportCandidate pending(UUID id, UUID userId) {
    return new MailImportCandidate(id, userId);
  }

  /** Confirms a reviewable candidate against the Ledger transaction created for it. */
  public void confirm(long expectedVersion, UUID transactionId) {
    requireVersion(expectedVersion);
    if (status != CandidateStatus.PENDING_REVIEW && status != CandidateStatus.DEFERRED)
      throw new IllegalStateException("Candidate is not reviewable");
    activeTransactionId = Objects.requireNonNull(transactionId, "transactionId is required");
    status = CandidateStatus.CONFIRMED;
    deferReason = null;
    version++;
  }

  /** Defers a reviewable candidate without allowing automatic reappearance. */
  public void defer(long expectedVersion, String reason) {
    requireVersion(expectedVersion);
    if (status != CandidateStatus.PENDING_REVIEW && status != CandidateStatus.DEFERRED)
      throw new IllegalStateException("Candidate is not reviewable");
    status = CandidateStatus.DEFERRED;
    deferReason = Objects.requireNonNull(reason, "reason is required");
    version++;
  }

  /** Discards a reviewable candidate from the default queue for the retention horizon. */
  public void discard(long expectedVersion) {
    requireVersion(expectedVersion);
    if (status != CandidateStatus.PENDING_REVIEW && status != CandidateStatus.DEFERRED)
      throw new IllegalStateException("Candidate is not reviewable");
    status = CandidateStatus.DISCARDED;
    version++;
  }

  /** Reopens a discarded candidate only after a deliberate user action. */
  public void reopen(long expectedVersion) {
    requireVersion(expectedVersion);
    if (status != CandidateStatus.DISCARDED)
      throw new IllegalStateException("Only discarded candidates can be reopened");
    status = CandidateStatus.PENDING_REVIEW;
    version++;
  }

  /** Applies the idempotent conditional transition for a matching Ledger deletion event. */
  public boolean deferForDeletedTransaction(UUID deletedTransactionId) {
    if (status != CandidateStatus.CONFIRMED
        || !Objects.equals(activeTransactionId, deletedTransactionId)) return false;
    lastConfirmedTransactionId = activeTransactionId;
    activeTransactionId = null;
    deferReason = "SOURCE_TRANSACTION_DELETED";
    status = CandidateStatus.DEFERRED;
    confirmationGeneration++;
    version++;
    return true;
  }

  public UUID id() {
    return id;
  }

  public UUID userId() {
    return userId;
  }

  public CandidateStatus status() {
    return status;
  }

  public long version() {
    return version;
  }

  public int confirmationGeneration() {
    return confirmationGeneration;
  }

  public UUID activeTransactionId() {
    return activeTransactionId;
  }

  public UUID lastConfirmedTransactionId() {
    return lastConfirmedTransactionId;
  }

  public String deferReason() {
    return deferReason;
  }

  private void requireVersion(long expectedVersion) {
    if (version != expectedVersion) throw new IllegalStateException("Candidate version is stale");
  }
}
