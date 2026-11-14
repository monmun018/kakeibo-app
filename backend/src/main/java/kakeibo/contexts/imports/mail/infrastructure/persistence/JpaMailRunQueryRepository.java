package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailRunQueryRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** JPA implementation of user-scoped manual import run reads. */
@Component
public class JpaMailRunQueryRepository implements MailRunQueryRepository {
    private final MailRunJpaRepository runs;

    /** Creates the run projection adapter over Spring Data queries. */
    public JpaMailRunQueryRepository(MailRunJpaRepository runs) {
        this.runs = runs;
    }

    @Override
    public Optional<RunView> findByUserId(UUID userId, UUID runId) {
        return runs.findByIdAndUserId(runId, userId).map(this::view);
    }

    @Override
    public List<RunView> findByUserId(UUID userId, int page, int size) {
        return runs.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size)).stream()
                .map(this::view)
                .toList();
    }

    private RunView view(MailImportRunEntity run) {
        return new RunView(
                run.getId(),
                run.getRange(),
                run.getStatus(),
                run.getAttemptCount(),
                run.getCreatedAt(),
                run.getUpdatedAt());
    }
}
