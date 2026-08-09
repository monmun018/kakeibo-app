package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.CandidateCursor;
import kakeibo.contexts.imports.mail.application.port.CandidatePage;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.imports.mail.application.port.CandidateSort;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReviewStore;
import kakeibo.contexts.imports.mail.application.port.PurgeCounts;
import kakeibo.contexts.imports.mail.application.port.RetentionCutoffs;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Provides deterministic candidate review pages and strict retention deletion boundaries. */
@Component
public class JpaMailImportCandidateStore implements MailImportCandidateReviewStore {
  private final EntityManager entityManager;
  private final MailImportCandidateRepository candidates;

  public JpaMailImportCandidateStore(
      EntityManager entityManager, MailImportCandidateRepository candidates) {
    this.entityManager = entityManager;
    this.candidates = candidates;
  }

  @Override
  public java.util.Optional<LockedCandidate> findLockedByUserId(UUID userId, UUID candidateId) {
    return candidates
        .findByIdForUpdate(candidateId)
        .filter(candidate -> candidate.getUserId().equals(userId))
        .map(this::toLockedCandidate);
  }

  @Override
  public void confirm(
      UUID candidateId,
      CandidateReviewUpdate update,
      UUID transactionId,
      long nextVersion,
      java.time.OffsetDateTime updatedAt) {
    MailImportCandidateEntity candidate = candidates.getReferenceById(candidateId);
    candidate.setAmount(update.amount());
    candidate.setTransactionDate(update.transactionDate());
    candidate.setMerchant(update.merchant());
    candidate.setAccountId(update.accountId());
    candidate.setCategoryId(update.categoryId());
    candidate.setNote(update.note());
    candidate.setActiveTransactionId(transactionId);
    candidate.setStatus("CONFIRMED");
    candidate.setDeferReason(null);
    candidate.setUpdatedAt(updatedAt);
  }

  @Override
  public void transition(
      UUID candidateId,
      String status,
      String deferReason,
      java.time.OffsetDateTime discardedAt,
      long nextVersion,
      java.time.OffsetDateTime updatedAt) {
    MailImportCandidateEntity candidate = candidates.getReferenceById(candidateId);
    candidate.setStatus(status);
    candidate.setDeferReason(deferReason);
    candidate.setDiscardedAt(discardedAt);
    candidate.setUpdatedAt(updatedAt);
  }

  @Override
  public void updateReview(
      UUID candidateId, CandidateReviewUpdate update, java.time.OffsetDateTime updatedAt) {
    MailImportCandidateEntity candidate = candidates.getReferenceById(candidateId);
    candidate.setAmount(update.amount());
    candidate.setTransactionDate(update.transactionDate());
    candidate.setMerchant(update.merchant());
    candidate.setAccountId(update.accountId());
    candidate.setCategoryId(update.categoryId());
    candidate.setNote(update.note());
    candidate.setUpdatedAt(updatedAt);
  }

  @Override
  @Transactional(readOnly = true)
  public java.util.Optional<CandidateView> findByUserId(UUID userId, UUID candidateId) {
    return candidates.findByIdAndUserId(candidateId, userId).map(this::toView);
  }

  @Override
  public boolean deferForDeletedTransaction(
      UUID userId, UUID transactionId, java.time.OffsetDateTime updatedAt) {
    return candidates.deferForDeletedTransaction(userId, transactionId, updatedAt) == 1;
  }

  /** Returns a limit-plus-one tuple page so edits before the cursor cannot cause skipped rows. */
  @Override
  @Transactional(readOnly = true)
  public CandidatePage findPage(
      UUID userId, CandidateStatus status, CandidateCursor cursor, int limit, CandidateSort sort) {
    boolean ascending = sort == CandidateSort.TRANSACTION_DATE_ASC;
    String direction = ascending ? "asc" : "desc";
    String predicate =
        cursor == null
            ? ""
            : " and (c.transactionDate "
                + (ascending ? ">" : "<")
                + " :date or (c.transactionDate = :date and c.createdAt "
                + (ascending ? ">" : "<")
                + " :createdAt) or (c.transactionDate = :date and c.createdAt = :createdAt and c.id "
                + (ascending ? ">" : "<")
                + " :id))";
    var query =
        entityManager.createQuery(
            "select c from MailImportCandidateEntity c where c.userId = :userId and c.status = :status"
                + predicate
                + " order by c.transactionDate "
                + direction
                + ", c.createdAt "
                + direction
                + ", c.id "
                + direction,
            MailImportCandidateEntity.class);
    query
        .setParameter("userId", userId)
        .setParameter("status", status.name())
        .setMaxResults(limit + 1);
    if (cursor != null)
      query
          .setParameter("date", cursor.transactionDate())
          .setParameter("createdAt", cursor.createdAt())
          .setParameter("id", cursor.id());
    List<MailImportCandidateEntity> rows = new ArrayList<>(query.getResultList());
    CandidateCursor next = null;
    if (rows.size() > limit) {
      rows.removeLast();
      MailImportCandidateEntity last = rows.getLast();
      next = new CandidateCursor(last.getTransactionDate(), last.getCreatedAt(), last.getId());
    }
    long total =
        entityManager
            .createQuery(
                "select count(c) from MailImportCandidateEntity c where c.userId = :userId and c.status = :status",
                Long.class)
            .setParameter("userId", userId)
            .setParameter("status", status.name())
            .getSingleResult();
    return new CandidatePage(rows.stream().map(this::toView).toList(), next, total);
  }

  /** Deletes only records strictly older than their independently supplied retention cutoffs. */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public PurgeCounts purgeBefore(RetentionCutoffs cutoffs) {
    int runs =
        entityManager
            .createQuery("delete from MailImportRunEntity r where r.createdAt < :cutoff")
            .setParameter("cutoff", cutoffs.runsBefore())
            .executeUpdate();
    int sessions =
        entityManager
            .createQuery(
                "delete from MailImportVerificationSessionEntity s where s.createdAt < :cutoff")
            .setParameter("cutoff", cutoffs.verificationBefore())
            .executeUpdate();
    int messages =
        entityManager
            .createQuery("delete from MailImportMessageEntity m where m.auditExpiresAt < :cutoff")
            .setParameter("cutoff", cutoffs.auditBefore())
            .executeUpdate();
    int candidates =
        entityManager
            .createQuery(
                "delete from MailImportCandidateEntity c where c.status = 'DISCARDED' and c.discardedAt < :cutoff")
            .setParameter("cutoff", cutoffs.discardedBefore())
            .executeUpdate();
    return new PurgeCounts(runs, sessions, messages, candidates);
  }

  private CandidateView toView(MailImportCandidateEntity candidate) {
    return new CandidateView(
        candidate.getId(),
        CandidateStatus.valueOf(candidate.getStatus()),
        candidate.getVersion(),
        candidate.getAmount(),
        candidate.getTransactionDate(),
        candidate.getMerchant(),
        candidate.getAccountId(),
        candidate.getCategoryId(),
        candidate.getNote());
  }

  private LockedCandidate toLockedCandidate(MailImportCandidateEntity candidate) {
    return new LockedCandidate(
        candidate.getId(),
        candidate.getVersion(),
        candidate.getStatus(),
        candidate.getConfirmationGeneration(),
        candidate.getAmount(),
        candidate.getTransactionDate(),
        candidate.getMerchant(),
        candidate.getAccountId(),
        candidate.getCategoryId(),
        candidate.getNote(),
        candidate.getPostingStatus(),
        candidate.getProviderTransactionId(),
        candidate.getSourceMessageFingerprint());
  }
}
