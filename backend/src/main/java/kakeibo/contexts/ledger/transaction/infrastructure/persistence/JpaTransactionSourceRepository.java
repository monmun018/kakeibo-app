package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Persists imported-transaction provenance in the dedicated source metadata table. */
@Repository
public class JpaTransactionSourceRepository implements TransactionSourceRepository {
    private final TransactionJpaRepository transactions;
    private final TransactionSourceMetadataRepository sources;

    /** Creates the source repository with transaction relationship and metadata row access. */
    public JpaTransactionSourceRepository(
            TransactionJpaRepository transactions, TransactionSourceMetadataRepository sources) {
        this.transactions = transactions;
        this.sources = sources;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public TransactionSource upsert(UUID transactionId, TransactionSource source) {
        TransactionSourceMetadataEntity entity =
                sources.findByTransactionId(transactionId).orElseGet(TransactionSourceMetadataEntity::new);
        entity.setTransaction(
                transactions
                        .findById(transactionId)
                        .orElseThrow(() -> new NotFoundException("Transaction not found")));
        copy(source, entity);
        sources.save(entity);
        return source;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public Optional<TransactionSource> find(UUID transactionId) {
        return sources.findByTransactionId(transactionId).map(this::toDomain);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> findTransactionIdBySourceDocumentRef(String sourceDocumentRef) {
        return sources
                .findFirstBySourceDocumentRef(sourceDocumentRef)
                .map(entity -> entity.getTransaction().getId());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public java.util.Set<String> findReferencedSourceDocumentRefs(UUID userId) {
        return sources.findReferencedSourceDocumentRefs(userId);
    }

    /** Copies source-only facts without modifying transaction aggregate persistence. */
    private void copy(TransactionSource source, TransactionSourceMetadataEntity entity) {
        entity.setSourceType(source.sourceType());
        entity.setProvider(source.provider());
        entity.setProviderAccountRef(source.providerAccountRef());
        entity.setProviderTransactionId(source.providerTransactionId());
        entity.setProviderPendingId(source.providerPendingId());
        entity.setImportSessionId(source.importSessionId());
        entity.setSourceFileHash(source.sourceFileHash());
        entity.setSourceRowHash(source.sourceRowHash());
        entity.setDedupeKey(source.dedupeKey());
        entity.setRawPayloadJson(source.rawPayloadJson());
        entity.setFirstSeenAt(source.firstSeenAt());
        entity.setLastSeenAt(source.lastSeenAt());
        entity.setProviderCode(source.providerCode());
        entity.setSourceDocumentRef(source.sourceDocumentRef());
        entity.setSourceMode(source.sourceMode());
    }

    /** Maps one source row without leaking its JPA relationship into the domain value. */
    private TransactionSource toDomain(TransactionSourceMetadataEntity entity) {
        return new TransactionSource(
                entity.getSourceType(),
                entity.getProvider(),
                entity.getProviderAccountRef(),
                entity.getProviderTransactionId(),
                entity.getProviderPendingId(),
                entity.getImportSessionId(),
                entity.getSourceFileHash(),
                entity.getSourceRowHash(),
                entity.getDedupeKey(),
                entity.getRawPayloadJson(),
                entity.getFirstSeenAt(),
                entity.getLastSeenAt(),
                entity.getProviderCode(),
                entity.getSourceDocumentRef(),
                entity.getSourceMode());
    }
}
