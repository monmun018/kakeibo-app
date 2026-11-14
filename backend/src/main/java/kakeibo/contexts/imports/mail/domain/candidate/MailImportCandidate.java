package kakeibo.contexts.imports.mail.domain.candidate;

import java.util.Objects;
import java.util.UUID;

/** Framework-free candidate aggregate that enforces review and Ledger-deletion transitions. */
public final class MailImportCandidate {
    private final UUID id;
    private final UUID userId;
    private final String provider;
    private final String providerMessageType;
    private final String providerTransactionId;
    private final String sourceMessageFingerprint;
    private CandidateStatus status = CandidateStatus.PENDING_REVIEW;
    private long version;
    private int confirmationGeneration = 1;
    private UUID activeTransactionId;
    private UUID lastConfirmedTransactionId;
    private String deferReason;

    private MailImportCandidate(
            UUID id,
            UUID userId,
            String provider,
            String providerMessageType,
            String providerTransactionId,
            String sourceMessageFingerprint) {
        this.id = Objects.requireNonNull(id, "id is required");
        this.userId = Objects.requireNonNull(userId, "userId is required");
        this.provider = Objects.requireNonNull(provider, "provider is required");
        this.providerMessageType =
                Objects.requireNonNull(providerMessageType, "providerMessageType is required");
        this.providerTransactionId =
                Objects.requireNonNull(providerTransactionId, "providerTransactionId is required");
        this.sourceMessageFingerprint =
                Objects.requireNonNull(sourceMessageFingerprint, "sourceMessageFingerprint is required");
    }

    /**
     * Creates a candidate awaiting explicit user review with immutable provider and source identity.
     */
    public static MailImportCandidate pending(
            UUID id,
            UUID userId,
            String provider,
            String providerMessageType,
            String providerTransactionId,
            String sourceMessageFingerprint) {
        return new MailImportCandidate(
                id,
                userId,
                provider,
                providerMessageType,
                providerTransactionId,
                sourceMessageFingerprint);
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
        boolean matchesActiveConfirmation =
                status == CandidateStatus.CONFIRMED
                        && Objects.equals(activeTransactionId, deletedTransactionId);
        if (!matchesActiveConfirmation) {
            return false;
        }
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

    /** Returns the immutable provider that supplied this candidate. */
    public String provider() {
        return provider;
    }

    /** Returns the immutable provider-specific transaction template type. */
    public String providerMessageType() {
        return providerMessageType;
    }

    /** Returns the immutable provider transaction identifier used for event uniqueness. */
    public String providerTransactionId() {
        return providerTransactionId;
    }

    /** Returns the immutable source fingerprint propagated to the Ledger source metadata bridge. */
    public String sourceMessageFingerprint() {
        return sourceMessageFingerprint;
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

    /**
     * Enforces optimistic-version concurrency by requiring {@code expectedVersion} to match the
     * current aggregate version.
     *
     * @throws IllegalStateException when the candidate has been modified concurrently
     */
    private void requireVersion(long expectedVersion) {
        if (version != expectedVersion) {
            throw new IllegalStateException("Candidate version is stale");
        }
    }
}
