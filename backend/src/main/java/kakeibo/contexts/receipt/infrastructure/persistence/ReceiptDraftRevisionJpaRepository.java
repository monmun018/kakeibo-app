package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data JPA repository for {@link ReceiptDraftRevisionEntity}. */
public interface ReceiptDraftRevisionJpaRepository
        extends JpaRepository<ReceiptDraftRevisionEntity, UUID> {
    List<ReceiptDraftRevisionEntity> findByDraftIdOrderByVersionDesc(UUID draftId);

    Optional<ReceiptDraftRevisionEntity> findByDraftIdAndVersion(UUID draftId, Long version);
}
