package kakeibo.contexts.imports.mail.application;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailCandidateRepository.LockedCandidate;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionValidator;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1;
import kakeibo.contexts.ledger.transaction.application.ValidateImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Owns locked candidate review transitions and their atomic Ledger transaction bridge. */
@Service
public class MailCandidateCommandService {
    private final MailCandidateRepository candidates;
    private final TransactionCommands transactions;
    private final ImportedTransactionValidator transactionValidator;
    private final TransactionTemplate requiresNewTransaction;

    /**
     * Creates the candidate workflow with Ledger command-side contracts and isolated bulk-action
     * transactions.
     */
    @Autowired
    public MailCandidateCommandService(
            MailCandidateRepository candidates,
            TransactionCommands transactions,
            ImportedTransactionValidator transactionValidator,
            PlatformTransactionManager transactionManager) {
        this.candidates = candidates;
        this.transactions = transactions;
        this.transactionValidator = transactionValidator;
        this.requiresNewTransaction = new TransactionTemplate(transactionManager);
        this.requiresNewTransaction.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    MailCandidateCommandService(
            MailCandidateRepository candidates,
            TransactionCommands transactions,
            ImportedTransactionValidator transactionValidator) {
        this.candidates = candidates;
        this.transactions = transactions;
        this.transactionValidator = transactionValidator;
        this.requiresNewTransaction = null;
    }

    /**
     * Confirms a locked candidate and creates its canonical Ledger transaction in one transaction.
     */
    @Transactional
    public CandidateActionResult confirm(
            UUID userId, UUID candidateId, long expectedVersion, CandidateReviewUpdate update) {
        LockedCandidate candidate = requireLockedOwned(userId, candidateId);
        requireVersion(candidate, expectedVersion);
        requireReviewable(candidate);
        requireCompleteReview(update);
        validateReview(userId, candidate, update);
        UUID transactionId = recordTransaction(userId, candidate, update);
        long nextVersion = candidate.version() + 1;
        candidates.confirm(candidate.id(), update, transactionId, nextVersion, OffsetDateTime.now());
        return new CandidateActionResult(candidate.id(), "CONFIRMED", nextVersion);
    }

    /** Confirms an already completed review using the values persisted by the preceding PATCH. */
    @Transactional
    public CandidateActionResult confirm(UUID userId, UUID candidateId, long expectedVersion) {
        LockedCandidate candidate = requireLockedOwned(userId, candidateId);
        requireVersion(candidate, expectedVersion);
        return confirm(userId, candidateId, expectedVersion, reviewUpdate(candidate));
    }

    /** Applies editable review fields while retaining the candidate in its current review state. */
    @Transactional
    public CandidateActionResult update(
            UUID userId, UUID candidateId, long expectedVersion, CandidateReviewUpdate update) {
        LockedCandidate candidate = requireLockedOwned(userId, candidateId);
        requireVersion(candidate, expectedVersion);
        requireReviewable(candidate);
        requireCompleteReview(update);
        validateReview(userId, candidate, update);
        long nextVersion = candidate.version() + 1;
        candidates.updateReview(candidate.id(), update, OffsetDateTime.now());
        return new CandidateActionResult(candidate.id(), candidate.status(), nextVersion);
    }

    /** Defers a candidate without creating a Ledger transaction. */
    @Transactional
    public CandidateActionResult defer(UUID userId, UUID candidateId, long expectedVersion) {
        LockedCandidate candidate = requireLockedOwned(userId, candidateId);
        requireVersion(candidate, expectedVersion);
        requireReviewable(candidate);
        long nextVersion = candidate.version() + 1;
        candidates.transition(
                candidate.id(), "DEFERRED", "USER_DEFERRED", null, nextVersion, OffsetDateTime.now());
        return new CandidateActionResult(candidate.id(), "DEFERRED", nextVersion);
    }

    /**
     * Confirms up to fifty explicitly selected candidates in isolated transactions, applying an
     * optional fallback account and category when the candidate has none assigned.
     *
     * @param userId owner of the candidates
     * @param actions candidate ids and expected versions
     * @param defaultAccountId optional account id to apply to unassigned candidates
     * @param defaultCategoryId optional category id to apply to unassigned candidates
     * @return partial outcomes for every candidate
     */
    public BulkCandidateActionResult bulkConfirm(
            UUID userId,
            java.util.List<BulkCandidateAction> actions,
            UUID defaultAccountId,
            UUID defaultCategoryId) {
        if (actions == null || actions.isEmpty() || actions.size() > 50) {
            throw new IllegalArgumentException("MAIL_IMPORT_LIMIT_EXCEEDED");
        }
        if (requiresNewTransaction == null) {
            throw new IllegalStateException("Bulk actions require an application transaction manager");
        }
        java.util.List<BulkCandidateOutcome> outcomes = new java.util.ArrayList<>();
        for (BulkCandidateAction action : actions) {
            try {
                CandidateActionResult result =
                        requiresNewTransaction.execute(
                                ignored ->
                                        confirmWithDefaults(
                                                userId,
                                                action.candidateId(),
                                                action.expectedVersion(),
                                                action.accountId() != null ? action.accountId() : defaultAccountId,
                                                action.categoryId() != null ? action.categoryId() : defaultCategoryId));
                outcomes.add(new BulkCandidateOutcome(action.candidateId(), "SUCCEEDED", result.version()));
            } catch (MailImportCandidateVersionConflictException exception) {
                outcomes.add(new BulkCandidateOutcome(action.candidateId(), "VERSION_CONFLICT", null));
            } catch (RuntimeException exception) {
                outcomes.add(new BulkCandidateOutcome(action.candidateId(), "FAILED", null));
            }
        }
        return new BulkCandidateActionResult(outcomes);
    }

    /**
     * Confirms a candidate applying action-level overrides, existing candidate values, or fallback
     * defaults.
     *
     * @param userId owner of the candidate
     * @param candidateId candidate identifier
     * @param expectedVersion optimistic locking version
     * @param overrideAccountId action-level account override
     * @param overrideCategoryId action-level category override
     * @param defaultAccountId request-level fallback account
     * @param defaultCategoryId request-level fallback category
     * @return result with new status and version
     */
    @Transactional
    public CandidateActionResult confirmWithDefaults(
            UUID userId,
            UUID candidateId,
            long expectedVersion,
            UUID overrideAccountId,
            UUID overrideCategoryId,
            UUID defaultAccountId,
            UUID defaultCategoryId) {
        // Step 1: Lock and verify the candidate
        LockedCandidate candidate = requireLockedOwned(userId, candidateId);
        requireVersion(candidate, expectedVersion);

        // Step 2: Determine effective review fields: action override > candidate value > fallback
        // default
        UUID effectiveAccountId =
                overrideAccountId != null
                        ? overrideAccountId
                        : (candidate.accountId() != null ? candidate.accountId() : defaultAccountId);
        UUID effectiveCategoryId =
                overrideCategoryId != null
                        ? overrideCategoryId
                        : (candidate.categoryId() != null ? candidate.categoryId() : defaultCategoryId);
        CandidateReviewUpdate update =
                new CandidateReviewUpdate(
                        candidate.amount(),
                        candidate.transactionDate(),
                        candidate.merchant(),
                        effectiveAccountId,
                        effectiveCategoryId,
                        candidate.note());

        // Step 3: Perform normal review validation and ledger transaction creation
        return confirm(userId, candidateId, expectedVersion, update);
    }

    /** Confirms a candidate applying fallback account and category when the candidate has none. */
    @Transactional
    public CandidateActionResult confirmWithDefaults(
            UUID userId,
            UUID candidateId,
            long expectedVersion,
            UUID defaultAccountId,
            UUID defaultCategoryId) {
        return confirmWithDefaults(
                userId, candidateId, expectedVersion, null, null, defaultAccountId, defaultCategoryId);
    }

    /** Confirms up to fifty explicitly selected candidates, isolating every item transaction. */
    public BulkCandidateActionResult bulkConfirm(
            UUID userId, java.util.List<BulkCandidateAction> actions, CandidateReviewUpdate update) {
        if (actions == null || actions.isEmpty() || actions.size() > 50) {
            throw new IllegalArgumentException("MAIL_IMPORT_LIMIT_EXCEEDED");
        }
        if (requiresNewTransaction == null) {
            throw new IllegalStateException("Bulk actions require an application transaction manager");
        }
        java.util.List<BulkCandidateOutcome> outcomes = new java.util.ArrayList<>();
        for (BulkCandidateAction action : actions) {
            try {
                CandidateActionResult result =
                        requiresNewTransaction.execute(
                                ignored -> confirm(userId, action.candidateId(), action.expectedVersion(), update));
                outcomes.add(new BulkCandidateOutcome(action.candidateId(), "SUCCEEDED", result.version()));
            } catch (MailImportCandidateVersionConflictException exception) {
                outcomes.add(new BulkCandidateOutcome(action.candidateId(), "VERSION_CONFLICT", null));
            } catch (RuntimeException exception) {
                outcomes.add(new BulkCandidateOutcome(action.candidateId(), "FAILED", null));
            }
        }
        return new BulkCandidateActionResult(outcomes);
    }

    /** Confirms selected candidates using their persisted review values in isolated transactions. */
    public BulkCandidateActionResult bulkConfirm(
            UUID userId, java.util.List<BulkCandidateAction> actions) {
        return bulkConfirm(userId, actions, null, null);
    }

    /**
     * Defers selected candidates independently so a stale item cannot roll back the remaining page.
     */
    public BulkCandidateActionResult bulkDefer(
            UUID userId, java.util.List<BulkCandidateAction> actions) {
        return bulk(userId, actions, (id, version) -> defer(userId, id, version));
    }

    /**
     * Discards selected candidates independently so a stale item cannot roll back the remaining page.
     */
    public BulkCandidateActionResult bulkDiscard(
            UUID userId, java.util.List<BulkCandidateAction> actions) {
        return bulk(userId, actions, (id, version) -> discard(userId, id, version));
    }

    /** Discards a reviewable candidate so it leaves the default review queue. */
    @Transactional
    public CandidateActionResult discard(UUID userId, UUID candidateId, long expectedVersion) {
        LockedCandidate candidate = requireLockedOwned(userId, candidateId);
        requireVersion(candidate, expectedVersion);
        requireReviewable(candidate);
        OffsetDateTime now = OffsetDateTime.now();
        long nextVersion = candidate.version() + 1;
        candidates.transition(candidate.id(), "DISCARDED", null, now, nextVersion, now);
        return new CandidateActionResult(candidate.id(), "DISCARDED", nextVersion);
    }

    /** Reopens only a deliberately discarded candidate. */
    @Transactional
    public CandidateActionResult reopen(UUID userId, UUID candidateId, long expectedVersion) {
        LockedCandidate candidate = requireLockedOwned(userId, candidateId);
        requireVersion(candidate, expectedVersion);
        if (!"DISCARDED".equals(candidate.status()))
            throw new MailImportCandidateNotReviewableException();
        long nextVersion = candidate.version() + 1;
        candidates.transition(
                candidate.id(), "PENDING_REVIEW", null, null, nextVersion, OffsetDateTime.now());
        return new CandidateActionResult(candidate.id(), "PENDING_REVIEW", nextVersion);
    }

    /** Applies a Ledger deletion event conditionally, making duplicate delivery a no-op. */
    @Transactional
    public void onTransactionDeleted(TransactionDeletedV1 event) {
        candidates.deferForDeletedTransaction(event.userId(), event.transactionId(), event.deletedAt());
    }

    private LockedCandidate requireLockedOwned(UUID userId, UUID candidateId) {
        return candidates
                .findLockedByUserId(userId, candidateId)
                .orElseThrow(() -> new NotFoundException("Mail import candidate not found"));
    }

    private void requireVersion(LockedCandidate candidate, long expectedVersion) {
        if (candidate.version() != expectedVersion)
            throw new MailImportCandidateVersionConflictException();
    }

    private void requireReviewable(LockedCandidate candidate) {
        if (!"PENDING_REVIEW".equals(candidate.status()) && !"DEFERRED".equals(candidate.status())) {
            throw new MailImportCandidateNotReviewableException();
        }
    }

    private void requireCompleteReview(CandidateReviewUpdate update) {
        if (update == null
                || update.amount() == null
                || update.transactionDate() == null
                || update.merchant() == null
                || update.accountId() == null) {
            throw new IllegalArgumentException(
                    "Candidate review requires amount, date, merchant and account");
        }
    }

    private CandidateReviewUpdate reviewUpdate(LockedCandidate candidate) {
        return new CandidateReviewUpdate(
                candidate.amount(),
                candidate.transactionDate(),
                candidate.merchant(),
                candidate.accountId(),
                candidate.categoryId(),
                candidate.note());
    }

    /** Maps reviewed candidate data to the only Ledger transaction shape Mail Import may create. */
    private RecordImportedTransactionCommand transactionCommand(
            UUID userId, LockedCandidate candidate, CandidateReviewUpdate update) {
        OffsetDateTime now = OffsetDateTime.now();
        PostingStatus postingStatus = postingStatus(candidate.postingStatus());
        return new RecordImportedTransactionCommand(
                userId,
                update.accountId(),
                update.categoryId(),
                TransactionType.EXPENSE,
                new Money(update.amount(), Currency.JPY),
                update.transactionDate(),
                update.merchant(),
                update.note(),
                postingStatus,
                true,
                "mail-candidate:" + candidate.id() + ":" + candidate.confirmationGeneration(),
                now,
                new TransactionSource(
                        "mail",
                        "mercari",
                        null,
                        candidate.providerTransactionId(),
                        postingStatus == PostingStatus.PENDING ? candidate.providerTransactionId() : null,
                        null,
                        null,
                        candidate.sourceMessageFingerprint(),
                        null,
                        null,
                        now,
                        now));
    }

    /** Checks editable review facts through Ledger's command-side validation boundary. */
    private void validateReview(
            UUID userId, LockedCandidate candidate, CandidateReviewUpdate update) {
        try {
            transactionValidator.validate(
                    new ValidateImportedTransactionCommand(
                            userId,
                            update.accountId(),
                            update.categoryId(),
                            TransactionType.EXPENSE,
                            new Money(update.amount(), Currency.JPY),
                            update.transactionDate(),
                            postingStatus(candidate.postingStatus())));
        } catch (IllegalArgumentException | NotFoundException exception) {
            if (exception.getMessage() != null
                    && exception.getMessage().contains("Account currency must match")) {
                throw new MailImportAccountCurrencyMismatchException(exception);
            }
            throw new MailImportInvalidCandidateReviewException(exception);
        }
    }

    /** Records the reviewed Mail transaction while retaining the stable currency error contract. */
    private UUID recordTransaction(
            UUID userId, LockedCandidate candidate, CandidateReviewUpdate update) {
        try {
            return transactions.recordImportedTransaction(transactionCommand(userId, candidate, update));
        } catch (IllegalArgumentException exception) {
            if (exception.getMessage() != null
                    && exception.getMessage().contains("Account currency must match")) {
                throw new MailImportAccountCurrencyMismatchException(exception);
            }
            throw exception;
        }
    }

    /** Converts the provider's lowercase status into Ledger's posting status. */
    private PostingStatus postingStatus(String raw) {
        if ("posted".equalsIgnoreCase(raw)) {
            return PostingStatus.POSTED;
        }
        if ("pending".equalsIgnoreCase(raw)) {
            return PostingStatus.PENDING;
        }
        throw new IllegalArgumentException("posting status must be posted or pending");
    }

    private BulkCandidateActionResult bulk(
            UUID userId, java.util.List<BulkCandidateAction> actions, CandidateAction operation) {
        if (actions == null || actions.isEmpty() || actions.size() > 50) {
            throw new IllegalArgumentException("MAIL_IMPORT_LIMIT_EXCEEDED");
        }
        if (requiresNewTransaction == null) {
            throw new IllegalStateException("Bulk actions require an application transaction manager");
        }
        java.util.List<BulkCandidateOutcome> outcomes = new java.util.ArrayList<>();
        for (BulkCandidateAction action : actions) {
            try {
                CandidateActionResult result =
                        requiresNewTransaction.execute(
                                ignored -> operation.apply(action.candidateId(), action.expectedVersion()));
                outcomes.add(new BulkCandidateOutcome(action.candidateId(), "SUCCEEDED", result.version()));
            } catch (MailImportCandidateVersionConflictException exception) {
                outcomes.add(new BulkCandidateOutcome(action.candidateId(), "VERSION_CONFLICT", null));
            } catch (RuntimeException exception) {
                outcomes.add(new BulkCandidateOutcome(action.candidateId(), "FAILED", null));
            }
        }
        return new BulkCandidateActionResult(outcomes);
    }

    @FunctionalInterface
    private interface CandidateAction {
        CandidateActionResult apply(UUID candidateId, long expectedVersion);
    }

    /** Stable result for an individual review lifecycle action. */
    public record CandidateActionResult(UUID candidateId, String status, long version) {}

    /** Explicit candidate/version pair accepted by bulk review actions. */
    public record BulkCandidateAction(
            UUID candidateId, long expectedVersion, UUID accountId, UUID categoryId) {
        public BulkCandidateAction(UUID candidateId, long expectedVersion) {
            this(candidateId, expectedVersion, null, null);
        }
    }

    /** Ordered partial outcome response for a bulk action. */
    public record BulkCandidateActionResult(java.util.List<BulkCandidateOutcome> outcomes) {}

    /** Per-candidate bulk status that lets callers present partial results without retries. */
    public record BulkCandidateOutcome(UUID candidateId, String status, Long version) {}
}
