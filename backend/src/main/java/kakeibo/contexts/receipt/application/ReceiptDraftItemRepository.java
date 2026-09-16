package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftItem;

/** Port interface for persisting and loading {@link ReceiptDraftItem} records. */
public interface ReceiptDraftItemRepository {
  Optional<ReceiptDraftItem> findById(UUID id);

  List<ReceiptDraftItem> findByDraftIdOrderByOrdinalAsc(UUID draftId);

  ReceiptDraftItem save(ReceiptDraftItem item);

  List<ReceiptDraftItem> saveAll(List<ReceiptDraftItem> items);

  void deleteByDraftId(UUID draftId);

  void deleteAll(List<ReceiptDraftItem> items);
}
