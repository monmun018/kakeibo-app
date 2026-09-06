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

  /** Protects source documents still used by surviving counterpart transactions. */
  @Query(
      "select distinct sm.sourceDocumentRef from TransactionSourceMetadataEntity sm where sm.transaction.userId = :userId and sm.transaction.deletedAt is null and sm.sourceDocumentRef is not null")
  java.util.Set<String> findReferencedSourceDocumentRefs(@Param("userId") UUID userId);

  Optional<TransactionSourceMetadataEntity> findByTransactionId(UUID transactionId);

  Optional<TransactionSourceMetadataEntity> findFirstBySourceDocumentRef(String sourceDocumentRef);

  @Query("select sm from TransactionSourceMetadataEntity sm where sm.transaction.id in :txIds")
  List<TransactionSourceMetadataEntity> findByTransactionIdIn(
      @Param("txIds") Collection<UUID> txIds);
}
