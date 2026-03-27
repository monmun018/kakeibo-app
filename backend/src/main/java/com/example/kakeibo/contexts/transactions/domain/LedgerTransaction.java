package com.example.kakeibo.contexts.transactions.domain;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record LedgerTransaction(
        UUID id,
        UUID userId,
        TransactionType transactionType,
        List<LedgerEntry> entries) {

    public LedgerTransaction {
        if (id == null || userId == null || transactionType == null) {
            throw new IllegalArgumentException("transaction identity and type are required");
        }
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException("ledger transaction must have at least one entry");
        }
    }

    public static LedgerTransaction singleWallet(
            UUID transactionId,
            LedgerAccountRef wallet,
            UUID categoryId,
            TransactionType transactionType,
            Money money,
            LocalDate txnDate,
            String note,
            OffsetDateTime createdAt) {
        if (wallet == null) {
            throw new IllegalArgumentException("wallet is required");
        }
        if (money == null) {
            throw new IllegalArgumentException("money is required");
        }
        if (!transactionType.isSingleWallet()) {
            throw new IllegalArgumentException("Use transfer() for transfer transactions");
        }
        EntryType entryType = EntryType.fromTransactionType(transactionType);
        LedgerEntry entry = LedgerEntry.record(
                UUID.randomUUID(),
                wallet.userId(),
                wallet.id(),
                categoryId,
                entryType,
                money,
                txnDate,
                note,
                null,
                createdAt);
        return new LedgerTransaction(transactionId, wallet.userId(), transactionType, List.of(entry));
    }

    public static LedgerTransaction transfer(
            UUID transactionId,
            LedgerAccountRef fromWallet,
            LedgerAccountRef toWallet,
            Money money,
            LocalDate txnDate,
            String note,
            OffsetDateTime createdAt) {
        if (fromWallet == null || toWallet == null) {
            throw new IllegalArgumentException("both wallets are required");
        }
        if (!fromWallet.userId().equals(toWallet.userId())) {
            throw new IllegalArgumentException("transfer wallets must belong to the same user");
        }
        if (fromWallet.id().equals(toWallet.id())) {
            throw new IllegalArgumentException("Cannot transfer to the same wallet");
        }
        fromWallet.assertSupports(money.currency());
        toWallet.assertSupports(money.currency());
        UUID transferGroupId = UUID.randomUUID();
        LedgerEntry debit = LedgerEntry.record(
                UUID.randomUUID(),
                fromWallet.userId(),
                fromWallet.id(),
                null,
                EntryType.TRANSFER_OUT,
                money,
                txnDate,
                note,
                transferGroupId,
                createdAt);
        LedgerEntry credit = LedgerEntry.record(
                UUID.randomUUID(),
                toWallet.userId(),
                toWallet.id(),
                null,
                EntryType.TRANSFER_IN,
                money,
                txnDate,
                note,
                transferGroupId,
                createdAt);
        return new LedgerTransaction(transactionId, fromWallet.userId(), TransactionType.TRANSFER, List.of(debit, credit));
    }

}
