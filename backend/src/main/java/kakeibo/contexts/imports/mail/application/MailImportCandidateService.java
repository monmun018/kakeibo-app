package kakeibo.contexts.imports.mail.application;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReviewStore;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReviewStore.LockedCandidate;
import kakeibo.contexts.imports.mail.application.port.MailTransactionCreationPort;
import kakeibo.contexts.imports.mail.application.port.MailTransactionCreationRequest;
import kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Owns locked candidate review transitions and their atomic Ledger transaction bridge. */
@Service
public class MailImportCandidateService {
  private final MailImportCandidateReviewStore candidates;
  private final MailTransactionCreationPort transactions;
  private final TransactionTemplate requiresNewTransaction;

  @Autowired
  public MailImportCandidateService(
      MailImportCandidateReviewStore candidates,
      MailTransactionCreationPort transactions,
      PlatformTransactionManager transactionManager) {
    this.candidates = candidates;
    this.transactions = transactions;
    this.requiresNewTransaction = new TransactionTemplate(transactionManager);
    this.requiresNewTransaction.setPropagationBehavior(
        TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  MailImportCandidateService(
      MailImportCandidateReviewStore candidates, MailTransactionCreationPort transactions) {
    this.candidates = candidates;
    this.transactions = transactions;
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
    MailTransactionCreationRequest transactionRequest =
        transactionRequest(userId, candidate, update);
    transactions.validate(transactionRequest);
    UUID transactionId = transactions.create(transactionRequest);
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
    transactions.validate(transactionRequest(userId, candidate, update));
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
    return bulk(userId, actions, (id, version) -> confirm(userId, id, version));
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

  /** Maps reviewed candidate data to the only transaction shape Mail Import may create. */
  private MailTransactionCreationRequest transactionRequest(
      UUID userId, LockedCandidate candidate, CandidateReviewUpdate update) {
    return new MailTransactionCreationRequest(
        candidate.id(),
        candidate.confirmationGeneration(),
        userId,
        update.accountId(),
        update.categoryId(),
        update.amount(),
        update.transactionDate(),
        update.merchant(),
        update.note(),
        candidate.postingStatus(),
        candidate.providerTransactionId(),
        candidate.sourceMessageFingerprint());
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
  public record BulkCandidateAction(UUID candidateId, long expectedVersion) {}

  /** Ordered partial outcome response for a bulk action. */
  public record BulkCandidateActionResult(java.util.List<BulkCandidateOutcome> outcomes) {}

  /** Per-candidate bulk status that lets callers present partial results without retries. */
  public record BulkCandidateOutcome(UUID candidateId, String status, Long version) {}
}
