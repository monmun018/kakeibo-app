package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftItem;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data JPA repository for {@link ReceiptDraftItem}. */
public interface ReceiptDraftItemJpaRepository extends JpaRepository<ReceiptDraftItem, UUID> {
  List<ReceiptDraftItem> findByDraftIdOrderByOrdinalAsc(UUID draftId);

  void deleteByDraftId(UUID draftId);
}
