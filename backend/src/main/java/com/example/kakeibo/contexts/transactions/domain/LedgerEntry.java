package com.example.kakeibo.contexts.transactions.domain;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record LedgerEntry(
        UUID id,
        UUID userId,
        UUID accountId,
        UUID categoryId,
        EntryType entryType,
        Money money,
        LocalDate txnDate,
        String note,
        UUID transferGroupId,
        OffsetDateTime createdAt) {

    public static LedgerEntry record(
            UUID entryId,
            UUID userId,
            UUID accountId,
            UUID categoryId,
            EntryType entryType,
            Money money,
            LocalDate txnDate,
            String note,
            UUID transferGroupId,
            OffsetDateTime createdAt) {
        if (entryId == null || userId == null || accountId == null) {
            throw new IllegalArgumentException("entry identity is required");
        }
        if (entryType == null || money == null) {
            throw new IllegalArgumentException("entryType and money are required");
        }
        if (txnDate == null || createdAt == null) {
            throw new IllegalArgumentException("txnDate and createdAt are required");
        }
        Money normalizedMoney = new Money(entryType.normalize(money.amount()), money.currency());
        return new LedgerEntry(
                entryId,
                userId,
                accountId,
                categoryId,
                entryType,
                normalizedMoney,
                txnDate,
                note,
                transferGroupId,
                createdAt);
    }
}
