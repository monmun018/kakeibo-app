package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.Receipt;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data JPA repository for the {@link Receipt} root aggregate. */
public interface ReceiptJpaRepository extends JpaRepository<Receipt, UUID> {

  Optional<Receipt> findByIdAndOwnerId(UUID id, UUID ownerId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT r FROM Receipt r WHERE r.id = :id AND r.ownerId = :ownerId")
  Optional<Receipt> findByIdAndOwnerIdForUpdate(
      @Param("id") UUID id, @Param("ownerId") UUID ownerId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT r FROM Receipt r WHERE r.id = :id")
  Optional<Receipt> findByIdForUpdate(@Param("id") UUID id);

  List<Receipt> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId, Pageable pageable);

  List<Receipt> findByOwnerIdAndStateOrderByCreatedAtDesc(
      UUID ownerId, ReceiptState state, Pageable pageable);
}
