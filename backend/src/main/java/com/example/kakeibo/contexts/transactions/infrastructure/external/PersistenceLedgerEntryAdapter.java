package com.example.kakeibo.contexts.transactions.infrastructure.external;

import com.example.kakeibo.contexts.transactions.application.port.LedgerEntryPort;
import com.example.kakeibo.contexts.transactions.domain.EntryType;
import com.example.kakeibo.contexts.transactions.domain.LedgerEntry;
import com.example.kakeibo.contexts.transactions.domain.PostedLedgerEntry;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.LedgerEntryEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.LedgerEntryMapper;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.LedgerEntryRepository;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceLedgerEntryAdapter implements LedgerEntryPort {

    private final LedgerEntryRepository ledgerEntryRepository;

    public PersistenceLedgerEntryAdapter(LedgerEntryRepository ledgerEntryRepository) {
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Override
    public Optional<PostedLedgerEntry> findActiveEntry(UUID userId, UUID entryId) {
        return ledgerEntryRepository.findByIdAndUserIdAndDeletedAtIsNull(entryId, userId)
                .map(this::toStoredEntry);
    }

    @Override
    public List<PostedLedgerEntry> findActiveTransferEntries(UUID userId, UUID transferGroupId) {
        return ledgerEntryRepository.findByUserIdAndTransferGroupIdAndDeletedAtIsNullOrderByCreatedAtAsc(userId, transferGroupId).stream()
                .map(this::toStoredEntry)
                .toList();
    }

    @Override
    public void saveNewEntries(List<LedgerEntry> entries) {
        ledgerEntryRepository.saveAll(entries.stream().map(LedgerEntryMapper::toEntity).toList());
    }

    @Override
    public void saveEntry(PostedLedgerEntry entry) {
        ledgerEntryRepository.save(toEntity(entry));
    }

    @Override
    public void saveEntries(List<PostedLedgerEntry> entries) {
        ledgerEntryRepository.saveAll(entries.stream().map(this::toEntity).toList());
    }

    private PostedLedgerEntry toStoredEntry(LedgerEntryEntity entity) {
        return new PostedLedgerEntry(
                entity.getId(),
                entity.getUserId(),
                entity.getAccountId(),
                entity.getCategoryId(),
                EntryType.fromString(entity.getEntryType()),
                entity.getAmount(),
                Currency.of(entity.getCurrency()),
                entity.getTxnDate(),
                entity.getNote(),
                entity.getTransferGroupId(),
                entity.getCreatedAt(),
                entity.getDeletedAt(),
                entity.getDeleteBatchId());
    }

    private LedgerEntryEntity toEntity(PostedLedgerEntry entry) {
        LedgerEntryEntity entity = new LedgerEntryEntity();
        entity.setId(entry.id());
        entity.setUserId(entry.userId());
        entity.setAccountId(entry.accountId());
        entity.setCategoryId(entry.categoryId());
        entity.setEntryType(entry.entryType().name());
        entity.setAmount(entry.amount());
        entity.setCurrency(entry.currency().code());
        entity.setTxnDate(entry.txnDate());
        entity.setNote(entry.note());
        entity.setTransferGroupId(entry.transferGroupId());
        entity.setCreatedAt(entry.createdAt());
        entity.setDeletedAt(entry.deletedAt());
        entity.setDeleteBatchId(entry.deleteBatchId());
        return entity;
    }
}
