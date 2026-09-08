package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftRevision;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data JPA repository for {@link ReceiptDraftRevision}. */
public interface ReceiptDraftRevisionJpaRepository
    extends JpaRepository<ReceiptDraftRevision, UUID> {
  List<ReceiptDraftRevision> findByDraftIdOrderByVersionDesc(UUID draftId);

  Optional<ReceiptDraftRevision> findByDraftIdAndVersion(UUID draftId, Long version);
}
