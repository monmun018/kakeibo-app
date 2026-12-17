package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailCategorySuggestionRepository;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.MerchantCategoryHint;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** JPA adapter for loading suggestion inputs and applying AI category choices safely. */
@Component
public class JpaMailCategorySuggestionRepository implements MailCategorySuggestionRepository {
    private static final Set<String> REVIEWABLE_STATUSES = Set.of("PENDING_REVIEW", "DEFERRED");

    private final MailCandidateJpaRepository candidates;

    /** Creates the suggestion persistence adapter over candidate JPA access. */
    public JpaMailCategorySuggestionRepository(MailCandidateJpaRepository candidates) {
        this.candidates = candidates;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CandidateForSuggestion> findCandidatesForSuggestion(
            UUID userId, List<UUID> candidateIds) {
        if (candidateIds.isEmpty()) {
            return List.of();
        }
        return candidates.findByUserIdAndIdIn(userId, candidateIds).stream()
                .map(
                        entity ->
                                new CandidateForSuggestion(
                                        entity.getId(),
                                        entity.getStatus(),
                                        entity.getCategoryId(),
                                        entity.getMerchant(),
                                        entity.getAmount(),
                                        entity.getCurrency(),
                                        entity.getTransactionDate(),
                                        entity.getPaymentMethod(),
                                        entity.getNote()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<MerchantCategoryHint> findTopConfirmedMerchantCategoryHints(
            UUID userId, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        List<Object[]> rows = candidates.findTopConfirmedMerchantCategoryPairs(userId, limit);
        List<MerchantCategoryHint> hints = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            if (row.length < 3 || row[0] == null || row[1] == null || row[2] == null) {
                continue;
            }
            String merchant = row[0].toString();
            UUID categoryId =
                    row[1] instanceof UUID uuid ? uuid : UUID.fromString(row[1].toString());
            long count = ((Number) row[2]).longValue();
            hints.add(new MerchantCategoryHint(merchant, categoryId, count));
        }
        return hints;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<CandidateView> applySuggestionIfUncategorized(
            UUID userId,
            UUID candidateId,
            UUID categoryId,
            String source,
            double confidence,
            OffsetDateTime updatedAt) {
        Optional<MailImportCandidateEntity> locked = candidates.findByIdForUpdate(candidateId);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        MailImportCandidateEntity entity = locked.get();
        if (!entity.getUserId().equals(userId)
                || !REVIEWABLE_STATUSES.contains(entity.getStatus())
                || entity.getCategoryId() != null) {
            return Optional.empty();
        }
        entity.setCategoryId(categoryId);
        entity.setCategorySuggestionSource(source);
        entity.setCategorySuggestionConfidence(confidence);
        entity.setUpdatedAt(updatedAt);
        MailImportCandidateEntity saved = candidates.saveAndFlush(entity);
        return Optional.of(
                new CandidateView(
                        saved.getId(),
                        CandidateStatus.valueOf(saved.getStatus()),
                        saved.getVersion(),
                        saved.getAmount(),
                        saved.getTransactionDate(),
                        saved.getMerchant(),
                        saved.getAccountId(),
                        saved.getCategoryId(),
                        saved.getNote(),
                        saved.getCategorySuggestionSource(),
                        saved.getCategorySuggestionConfidence()));
    }
}
