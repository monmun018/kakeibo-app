package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;

public interface ReceiptSessionStore {
  ReceiptSession save(ReceiptSession session);

  List<ReceiptSession> saveAll(List<ReceiptSession> sessions);

  Optional<ReceiptSession> findById(UUID receiptId);

  Optional<ReceiptSession> findOwned(UUID receiptId, UUID userId);

  Optional<ReceiptSession> findOwnedForUpdate(UUID receiptId, UUID userId);

  List<ReceiptSession> findPage(
      UUID userId,
      String status,
      OffsetDateTime cursorCreatedAt,
      UUID cursorId,
      int limit);

  List<ReceiptSession> findExpiredAwaitingUpload(OffsetDateTime now);
}
