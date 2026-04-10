package com.example.kakeibo.contexts.transactions.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountEntity;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountRepository;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import com.example.kakeibo.contexts.transactions.application.port.CanonicalTransactionPort;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionSourceMetadataEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionSourceMetadataRepository;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceCanonicalTransactionAdapter implements CanonicalTransactionPort {

    private final TransactionRepository transactionRepository;
    private final TransactionSourceMetadataRepository transactionSourceMetadataRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;

    public PersistenceCanonicalTransactionAdapter(
            TransactionRepository transactionRepository,
            TransactionSourceMetadataRepository transactionSourceMetadataRepository,
            AccountRepository accountRepository,
            CategoryRepository categoryRepository) {
        this.transactionRepository = transactionRepository;
        this.transactionSourceMetadataRepository = transactionSourceMetadataRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
    }

    @Override
    public StoredTransaction create(NewTransaction transaction) {
        TransactionEntity entity = new TransactionEntity();
        entity.setId(transaction.id());
        copy(transaction, entity);
        return toStored(transactionRepository.save(entity));
    }

    @Override
    public StoredTransaction update(StoredTransaction transaction) {
        TransactionEntity entity = transactionRepository.findById(transaction.id())
                .orElseThrow(() -> new NotFoundException("Transaction not found"));
        copy(transaction, entity);
        return toStored(transactionRepository.save(entity));
    }

    @Override
    public Optional<StoredTransaction> findActiveById(UUID userId, UUID transactionId) {
        return transactionRepository.findByIdAndUserIdAndDeletedAtIsNull(transactionId, userId).map(this::toStored);
    }

    @Override
    public Optional<StoredTransaction> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey) {
        return transactionRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).map(this::toStored);
    }

    @Override
    public boolean existsDuplicate(UUID userId, UUID accountId, java.time.LocalDate txnDate, BigDecimal amount, String note) {
        return transactionRepository.existsDuplicate(userId, accountId, txnDate, amount, note);
    }

    @Override
    public boolean hasActiveTransactions(UUID userId, UUID accountId) {
        return transactionRepository.existsActiveByUserIdAndAccountId(userId, accountId);
    }

    @Override
    public BigDecimal calculateAccountNetEffect(UUID accountId) {
        return transactionRepository.sumNetEffectByAccountId(accountId);
    }

    @Override
    public SourceMetadata upsertSourceMetadata(SourceMetadata sourceMetadata) {
        TransactionSourceMetadataEntity entity = transactionSourceMetadataRepository.findByTransactionId(sourceMetadata.transactionId())
                .orElseGet(TransactionSourceMetadataEntity::new);
        entity.setTransaction(transactionRepository.findById(sourceMetadata.transactionId())
                .orElseThrow(() -> new NotFoundException("Transaction not found")));
        entity.setSourceType(sourceMetadata.sourceType());
        entity.setProvider(sourceMetadata.provider());
        entity.setProviderAccountRef(sourceMetadata.providerAccountRef());
        entity.setProviderTransactionId(sourceMetadata.providerTransactionId());
        entity.setProviderPendingId(sourceMetadata.providerPendingId());
        entity.setImportSessionId(sourceMetadata.importSessionId());
        entity.setSourceFileHash(sourceMetadata.sourceFileHash());
        entity.setSourceRowHash(sourceMetadata.sourceRowHash());
        entity.setDedupeKey(sourceMetadata.dedupeKey());
        entity.setRawPayloadJson(sourceMetadata.rawPayloadJson());
        entity.setFirstSeenAt(sourceMetadata.firstSeenAt());
        entity.setLastSeenAt(sourceMetadata.lastSeenAt());
        return toSourceMetadata(transactionSourceMetadataRepository.save(entity));
    }

    @Override
    public Optional<SourceMetadata> findSourceMetadata(UUID transactionId) {
        return transactionSourceMetadataRepository.findByTransactionId(transactionId).map(this::toSourceMetadata);
    }

    private void copy(NewTransaction source, TransactionEntity target) {
        target.setUser(userRef(source.userId()));
        target.setAccount(accountRef(source.accountId()));
        target.setToAccount(source.toAccountId() != null ? accountRef(source.toAccountId()) : null);
        target.setCategory(source.categoryId() != null ? categoryRef(source.categoryId()) : null);
        target.setType(source.type().value());
        target.setAmount(source.amount());
        target.setCurrency(source.currency().code());
        target.setTxnDate(source.txnDate());
        target.setCounterpartyName(source.counterpartyName());
        target.setNote(source.note());
        target.setPostingStatus(source.postingStatus());
        target.setUserEdited(source.userEdited());
        target.setIdempotencyKey(source.idempotencyKey());
        target.setCreatedAt(source.createdAt());
        target.setUpdatedAt(source.updatedAt());
        target.setDeletedAt(source.deletedAt());
    }

    private void copy(StoredTransaction source, TransactionEntity target) {
        target.setUser(userRef(source.userId()));
        target.setAccount(accountRef(source.accountId()));
        target.setToAccount(source.toAccountId() != null ? accountRef(source.toAccountId()) : null);
        target.setCategory(source.categoryId() != null ? categoryRef(source.categoryId()) : null);
        target.setType(source.type().value());
        target.setAmount(source.amount());
        target.setCurrency(source.currency().code());
        target.setTxnDate(source.txnDate());
        target.setCounterpartyName(source.counterpartyName());
        target.setNote(source.note());
        target.setPostingStatus(source.postingStatus());
        target.setUserEdited(source.userEdited());
        target.setIdempotencyKey(source.idempotencyKey());
        target.setCreatedAt(source.createdAt());
        target.setUpdatedAt(source.updatedAt());
        target.setDeletedAt(source.deletedAt());
    }

    private StoredTransaction toStored(TransactionEntity entity) {
        return new StoredTransaction(
                entity.getId(),
                entity.getUser().getId(),
                entity.getAccount().getId(),
                entity.getToAccount() != null ? entity.getToAccount().getId() : null,
                entity.getCategory() != null ? entity.getCategory().getId() : null,
                ReadTransactionType.of(entity.getType()),
                entity.getAmount(),
                Currency.of(entity.getCurrency()),
                entity.getTxnDate(),
                entity.getCounterpartyName(),
                entity.getNote(),
                entity.getPostingStatus(),
                entity.isUserEdited(),
                entity.getIdempotencyKey(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getDeletedAt());
    }

    private SourceMetadata toSourceMetadata(TransactionSourceMetadataEntity entity) {
        return new SourceMetadata(
                entity.getTransaction().getId(),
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
                entity.getLastSeenAt());
    }

    private UserEntity userRef(UUID userId) {
        UserEntity user = new UserEntity();
        user.setId(userId);
        return user;
    }

    private AccountEntity accountRef(UUID accountId) {
        return accountRepository.findById(accountId).orElseThrow(() -> new NotFoundException("Account not found"));
    }

    private CategoryEntity categoryRef(UUID categoryId) {
        return categoryRepository.findById(categoryId).orElseThrow(() -> new NotFoundException("Category not found"));
    }
}
