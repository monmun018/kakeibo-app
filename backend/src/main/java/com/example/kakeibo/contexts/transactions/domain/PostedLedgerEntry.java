package com.example.kakeibo.contexts.transactions.domain;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record PostedLedgerEntry(
        UUID id,
        UUID userId,
        UUID accountId,
        UUID categoryId,
        EntryType entryType,
        BigDecimal amount,
        Currency currency,
        LocalDate txnDate,
        String note,
        UUID transferGroupId,
        OffsetDateTime createdAt,
        OffsetDateTime deletedAt,
        UUID deleteBatchId) {

    public PostedLedgerEntry withMutation(
            UUID nextAccountId,
            UUID nextCategoryId,
            EntryType nextEntryType,
            BigDecimal nextAmount,
            Currency nextCurrency,
            LocalDate nextTxnDate,
            String nextNote) {
        return new PostedLedgerEntry(
                id,
                userId,
                nextAccountId,
                nextCategoryId,
                nextEntryType,
                nextAmount,
                nextCurrency,
                nextTxnDate,
                nextNote,
                transferGroupId,
                createdAt,
                deletedAt,
                deleteBatchId);
    }

    public PostedLedgerEntry markDeleted(OffsetDateTime nextDeletedAt, UUID nextDeleteBatchId) {
        return new PostedLedgerEntry(
                id,
                userId,
                accountId,
                categoryId,
                entryType,
                amount,
                currency,
                txnDate,
                note,
                transferGroupId,
                createdAt,
                nextDeletedAt,
                nextDeleteBatchId);
    }
}
