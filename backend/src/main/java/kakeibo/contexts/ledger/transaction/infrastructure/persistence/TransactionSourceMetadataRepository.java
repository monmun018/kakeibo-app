package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionSourceMetadataRepository
    extends JpaRepository<TransactionSourceMetadataEntity, UUID> {

  Optional<TransactionSourceMetadataEntity> findByTransactionId(UUID transactionId);

  Optional<TransactionSourceMetadataEntity> findFirstBySourceDocumentRef(String sourceDocumentRef);

  @Query("select sm from TransactionSourceMetadataEntity sm where sm.transaction.id in :txIds")
  List<TransactionSourceMetadataEntity> findByTransactionIdIn(
      @Param("txIds") Collection<UUID> txIds);
}
