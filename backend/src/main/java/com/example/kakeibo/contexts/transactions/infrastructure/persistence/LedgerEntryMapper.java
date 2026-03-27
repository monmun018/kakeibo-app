package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import com.example.kakeibo.contexts.transactions.domain.EntryType;
import com.example.kakeibo.contexts.transactions.domain.LedgerEntry;
import com.example.kakeibo.contexts.transactions.domain.Money;

public final class LedgerEntryMapper {

    private LedgerEntryMapper() {
    }

    public static LedgerEntryEntity toEntity(LedgerEntry entry) {
        LedgerEntryEntity entity = new LedgerEntryEntity();
        entity.setId(entry.id());
        entity.setUserId(entry.userId());
        entity.setAccountId(entry.accountId());
        entity.setCategoryId(entry.categoryId());
        entity.setEntryType(entry.entryType().name());
        entity.setAmount(entry.money().amount());
        entity.setCurrency(entry.money().currencyCode());
        entity.setTxnDate(entry.txnDate());
        entity.setNote(entry.note());
        entity.setTransferGroupId(entry.transferGroupId());
        entity.setCreatedAt(entry.createdAt());
        return entity;
    }

    public static LedgerEntry toDomain(LedgerEntryEntity entity) {
        return new LedgerEntry(
                entity.getId(),
                entity.getUserId(),
                entity.getAccountId(),
                entity.getCategoryId(),
                EntryType.fromString(entity.getEntryType()),
                new Money(entity.getAmount(), entity.getCurrency()),
                entity.getTxnDate(),
                entity.getNote(),
                entity.getTransferGroupId(),
                entity.getCreatedAt());
    }
}
