package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/** Implements direct transaction projections without reconstructing write aggregates. */
@Component
public final class JpaTransactionQueryRepository implements TransactionQueryRepository {

    // Persisted source-mode codes and MUFG provider code stored in transaction_source_metadata.
    private static final short SOURCE_MODE_STRICT = 1;
    private static final short SOURCE_MODE_FLEXIBLE = 2;
    private static final short MUFG_PROVIDER_CODE = 101;

    private final TransactionJpaRepository transactions;
    private final TransactionSourceMetadataRepository sources;

    /** Creates the projection repository over transaction JPA rows. */
    public JpaTransactionQueryRepository(
            TransactionJpaRepository transactions, TransactionSourceMetadataRepository sources) {
        this.transactions = transactions;
        this.sources = sources;
    }

    @Override
    public BigDecimal currentNetEffect(UUID accountId) {
        BigDecimal effect = transactions.sumNetEffectByAccountId(accountId);
        return effect != null ? effect : BigDecimal.ZERO;
    }

    @Override
    public Optional<ReadTransactionRow> findById(UUID userId, UUID transactionId) {
        return transactions
                .findByIdAndUserIdAndDeletedAtIsNull(transactionId, userId)
                .map(
                        tx -> {
                            TransactionSourceMetadataEntity sm =
                                    sources.findByTransactionId(tx.getId()).orElse(null);
                            return toRow(tx, sm);
                        });
    }

    @Override
    public Optional<TransactionSource> findOwnedSource(UUID userId, UUID transactionId) {
        return transactions
                .findByIdAndUserIdAndDeletedAtIsNull(transactionId, userId)
                .flatMap(tx -> sources.findByTransactionId(tx.getId()))
                .map(JpaTransactionQueryRepository::toDomainSource);
    }

    @Override
    public Optional<UUID> findTransactionIdBySourceDocumentRef(String sourceDocumentRef) {
        return sources
                .findFirstBySourceDocumentRef(sourceDocumentRef)
                .map(entity -> entity.getTransaction().getId());
    }

    @Override
    public Set<String> findReferencedSourceDocumentRefs(UUID userId) {
        return sources.findReferencedSourceDocumentRefs(userId);
    }

    private static TransactionSource toDomainSource(TransactionSourceMetadataEntity entity) {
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

    @Override
    public ReadPage search(
            UUID userId,
            LocalDate fromDate,
            LocalDate toDate,
            UUID accountId,
            UUID categoryId,
            TransactionType type,
            String query,
            int page,
            int size) {
        var resultPage =
                transactions.searchByUserWithFilters(
                        userId,
                        fromDate,
                        toDate,
                        accountId,
                        categoryId,
                        type == null ? null : TransactionTypeMapper.toStorage(type),
                        query,
                        PageRequest.of(
                                Math.max(page, 0),
                                Math.max(size, 1),
                                Sort.by(Sort.Direction.DESC, "txnDate")
                                        .and(Sort.by(Sort.Direction.DESC, "createdAt"))));

        List<TransactionEntity> content = resultPage.getContent();
        Map<UUID, TransactionSourceMetadataEntity> sourceMap = loadSourceMetadataMap(content);

        return new ReadPage(
                content.stream().map(entity -> toRow(entity, sourceMap.get(entity.getId()))).toList(),
                resultPage.getNumber(),
                resultPage.getSize(),
                resultPage.getTotalElements());
    }

    @Override
    public List<ReadTransactionRow> findForCalendar(
            UUID userId,
            LocalDate fromDate,
            LocalDate toDate,
            UUID accountId,
            UUID categoryId,
            TransactionType type) {
        List<TransactionEntity> list =
                transactions.findVisibleByFilters(
                        userId,
                        fromDate,
                        toDate,
                        accountId,
                        categoryId,
                        type == null ? null : TransactionTypeMapper.toStorage(type));
        Map<UUID, TransactionSourceMetadataEntity> sourceMap = loadSourceMetadataMap(list);

        return list.stream().map(entity -> toRow(entity, sourceMap.get(entity.getId()))).toList();
    }

    @Override
    public Map<UUID, BigDecimal> expenseTotalsByCategory(
            UUID userId, LocalDate fromDate, LocalDate toDate) {
        return transactions
                .findVisibleByFilters(userId, fromDate, toDate, null, null, "expense")
                .stream()
                .filter(transaction -> transaction.getCategory() != null)
                .collect(
                        Collectors.groupingBy(
                                transaction -> transaction.getCategory().getId(),
                                Collectors.mapping(
                                        TransactionEntity::getAmount,
                                        Collectors.reducing(BigDecimal.ZERO, BigDecimal::add))));
    }

    private Map<UUID, TransactionSourceMetadataEntity> loadSourceMetadataMap(
            List<TransactionEntity> entities) {
        List<UUID> ids = entities.stream().map(TransactionEntity::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return sources.findByTransactionIdIn(ids).stream()
                .collect(
                        Collectors.toMap(
                                sm -> sm.getTransaction().getId(),
                                sm -> sm,
                                (existing, duplicate) -> existing));
    }

    /**
     * Maps a transaction row to the application projection, resolving legacy provider codes to
     * {@code null} on unknown codes, decoding persisted source modes ({@code 1=STRICT},
     * {@code 2=FLEXIBLE}), and exposing {@code resetAvailable} only for unlocked MUFG imports with
     * a source document reference.
     */
    private ReadTransactionRow toRow(TransactionEntity entity, TransactionSourceMetadataEntity sm) {
        Short providerCode = sm != null ? sm.getProviderCode() : null;
        String providerKey = null;
        if (providerCode != null) {
            try {
                AccountProvider provider = AccountProvider.fromCode(providerCode);
                providerKey = provider != null ? provider.key() : null;
            } catch (Exception ignored) {
                // Fallback for non-enum or legacy codes
            }
        }
        Short rawMode = sm != null ? sm.getSourceMode() : null;
        String sourceMode = decodeSourceMode(rawMode);
        String sourceDocRef = sm != null ? sm.getSourceDocumentRef() : null;
        boolean resetAvailable =
                providerCode != null
                        && providerCode == MUFG_PROVIDER_CODE
                        && rawMode != null
                        && rawMode == SOURCE_MODE_FLEXIBLE
                        && sourceDocRef != null;

        TransactionSourceSummary sourceSummary =
                providerCode != null || sourceMode != null
                        ? new TransactionSourceSummary(providerCode, providerKey, sourceMode, resetAvailable)
                        : null;

        return new ReadTransactionRow(
                entity.getId(),
                entity.getUserId(),
                entity.getAccount().getId(),
                entity.getToAccount() != null ? entity.getToAccount().getId() : null,
                entity.getCategory() != null ? entity.getCategory().getId() : null,
                TransactionTypeMapper.toDomain(entity.getType()),
                entity.getAmount(),
                Currency.of(entity.getCurrency()),
                entity.getTxnDate(),
                entity.getCounterpartyName(),
                entity.getNote(),
                entity.getPostingStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                sourceSummary,
                entity.getOriginKind(),
                entity.getOriginAccountId(),
                entity.getOriginAccountName(),
                entity.getOriginTransferDirection(),
                entity.getOriginOperationId(),
                entity.getOriginConvertedAt());
    }

    private String decodeSourceMode(Short rawMode) {
        if (rawMode == null) {
            return null;
        }
        if (rawMode == SOURCE_MODE_STRICT) {
            return "STRICT";
        }
        if (rawMode == SOURCE_MODE_FLEXIBLE) {
            return "FLEXIBLE";
        }
        return null;
    }
}
