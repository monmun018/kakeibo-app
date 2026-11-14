package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReceiptEventJpaRepository extends JpaRepository<ReceiptEventEntity, UUID> {
    List<ReceiptEventEntity> findByOwnerIdAndSequenceGreaterThanOrderBySequenceAsc(
            UUID ownerId, Long afterSequence);

    List<ReceiptEventEntity>
            findByOwnerIdAndSequenceGreaterThanAndSequenceLessThanEqualOrderBySequenceAsc(
                    UUID ownerId, Long afterSequence, Long upToSequence);

    @Query("SELECT e FROM ReceiptEventEntity e WHERE e.publishedAt IS NULL ORDER BY e.createdAt ASC")
    List<ReceiptEventEntity> findUnpublishedEvents();
}
