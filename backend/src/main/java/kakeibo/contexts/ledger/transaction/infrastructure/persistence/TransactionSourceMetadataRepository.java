package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA repository for persisting and querying transaction source provenance metadata,
 * including active source-document reference protection.
 */
public interface TransactionSourceMetadataRepository
        extends JpaRepository<TransactionSourceMetadataEntity, UUID> {

    /** Protects source documents still used by surviving counterpart transactions. */
    @Query(
            "select distinct sm.sourceDocumentRef from TransactionSourceMetadataEntity sm where sm.transaction.userId = :userId and sm.transaction.deletedAt is null and sm.sourceDocumentRef is not null")
    java.util.Set<String> findReferencedSourceDocumentRefs(@Param("userId") UUID userId);

    /** Returns the source metadata record associated with the given transaction ID, if present. */
    Optional<TransactionSourceMetadataEntity> findByTransactionId(UUID transactionId);

    /** Returns the first source metadata record matching the supplied source-document reference. */
    Optional<TransactionSourceMetadataEntity> findFirstBySourceDocumentRef(String sourceDocumentRef);

    /** Returns all source metadata records associated with the given transaction IDs, or empty if none match. */
    @Query("select sm from TransactionSourceMetadataEntity sm where sm.transaction.id in :txIds")
    List<TransactionSourceMetadataEntity> findByTransactionIdIn(
            @Param("txIds") Collection<UUID> txIds);
}
