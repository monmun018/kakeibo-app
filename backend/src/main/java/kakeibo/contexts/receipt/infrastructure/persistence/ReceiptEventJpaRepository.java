package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReceiptEventJpaRepository extends JpaRepository<ReceiptEvent, UUID> {
  List<ReceiptEvent> findByOwnerIdAndSequenceGreaterThanOrderBySequenceAsc(
      UUID ownerId, Long afterSequence);

  @Query("SELECT e FROM ReceiptEvent e WHERE e.publishedAt IS NULL ORDER BY e.createdAt ASC")
  List<ReceiptEvent> findUnpublishedEvents();
}
