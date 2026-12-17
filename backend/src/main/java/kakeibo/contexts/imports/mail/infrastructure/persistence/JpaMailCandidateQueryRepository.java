package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailCandidateQueryRepository;
import kakeibo.contexts.imports.mail.application.port.CandidateCursor;
import kakeibo.contexts.imports.mail.application.port.CandidatePage;
import kakeibo.contexts.imports.mail.application.port.CandidateSort;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Provides deterministic user-scoped candidate projections for review screens. */
@Component
public class JpaMailCandidateQueryRepository implements MailCandidateQueryRepository {
    private final EntityManager entityManager;
    private final MailCandidateJpaRepository candidates;

    /** Creates the candidate projection adapter over JPA query capabilities. */
    public JpaMailCandidateQueryRepository(
            EntityManager entityManager, MailCandidateJpaRepository candidates) {
        this.entityManager = entityManager;
        this.candidates = candidates;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CandidateView> findByUserId(UUID userId, UUID candidateId) {
        return candidates.findByIdAndUserId(candidateId, userId).map(this::toView);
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

    /** Maps persistence state to the application-owned candidate projection. */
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
                candidate.getNote(),
                candidate.getCategorySuggestionSource(),
                candidate.getCategorySuggestionConfidence());
    }
}
