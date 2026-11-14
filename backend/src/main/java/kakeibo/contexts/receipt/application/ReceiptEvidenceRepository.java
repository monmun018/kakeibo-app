package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptEvidence;

/** Port interface for persisting and loading {@link ReceiptEvidence} bounding box items. */
public interface ReceiptEvidenceRepository {
    /** Finds an evidence record by identifier, or returns {@link Optional#empty()} if absent. */
    Optional<ReceiptEvidence> findById(UUID id);

    /** Returns all evidence items associated with {@code extractionId}, or an empty list. */
    List<ReceiptEvidence> findByExtractionId(UUID extractionId);

    /** Returns all evidence items belonging to {@code receiptId}, or an empty list. */
    List<ReceiptEvidence> findByReceiptId(UUID receiptId);

    /** Returns evidence items for {@code receiptId} matching {@code fieldPath}, or an empty list. */
    List<ReceiptEvidence> findByReceiptIdAndFieldPath(UUID receiptId, String fieldPath);

    /** Persists a single evidence record and returns the saved state. */
    ReceiptEvidence save(ReceiptEvidence evidence);

    /** Persists a batch of evidence records and returns the saved entities. */
    List<ReceiptEvidence> saveAll(List<ReceiptEvidence> evidenceList);

    /** Deletes the supplied collection of evidence records. */
    void deleteAll(List<ReceiptEvidence> evidenceList);
}
