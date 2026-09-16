package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptEvidence;

/** Port interface for persisting and loading {@link ReceiptEvidence} bounding box items. */
public interface ReceiptEvidenceRepository {
  Optional<ReceiptEvidence> findById(UUID id);

  List<ReceiptEvidence> findByExtractionId(UUID extractionId);

  List<ReceiptEvidence> findByReceiptId(UUID receiptId);

  List<ReceiptEvidence> findByReceiptIdAndFieldPath(UUID receiptId, String fieldPath);

  ReceiptEvidence save(ReceiptEvidence evidence);

  List<ReceiptEvidence> saveAll(List<ReceiptEvidence> evidenceList);

  void deleteAll(List<ReceiptEvidence> evidenceList);
}
