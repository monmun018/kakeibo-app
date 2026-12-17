package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Objects;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailCandidateRepository;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.imports.mail.application.port.PurgeCounts;
import kakeibo.contexts.imports.mail.application.port.RetentionCutoffs;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Persists locked candidate review mutations and strict retention deletion boundaries. */
@Component
public class JpaMailCandidateRepository implements MailCandidateRepository {
    private final EntityManager entityManager;
    private final MailCandidateJpaRepository candidates;

    /** Creates the candidate mutation adapter and its retention query capability. */
    public JpaMailCandidateRepository(
            EntityManager entityManager, MailCandidateJpaRepository candidates) {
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
        if (!Objects.equals(candidate.getCategoryId(), update.categoryId())) {
            candidate.setCategorySuggestionSource(null);
            candidate.setCategorySuggestionConfidence(null);
        }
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
        if (!Objects.equals(candidate.getCategoryId(), update.categoryId())) {
            candidate.setCategorySuggestionSource(null);
            candidate.setCategorySuggestionConfidence(null);
        }
        candidate.setCategoryId(update.categoryId());
        candidate.setNote(update.note());
        candidate.setUpdatedAt(updatedAt);
    }

    @Override
    public boolean deferForDeletedTransaction(
            UUID userId, UUID transactionId, java.time.OffsetDateTime updatedAt) {
        return candidates.deferForDeletedTransaction(userId, transactionId, updatedAt) == 1;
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

    /** Maps a locked persistence row to the command-side review snapshot. */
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
