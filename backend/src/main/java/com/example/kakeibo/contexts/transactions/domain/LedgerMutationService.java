package com.example.kakeibo.contexts.transactions.domain;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class LedgerMutationService {

    public void validateRecordSingleEntry(TransactionType transactionType, BigDecimal amount) {
        if (transactionType == null || !transactionType.isSingleWallet()) {
            throw new IllegalArgumentException("entryType must be INCOME, EXPENSE, ADJUSTMENT or OPENING_BALANCE");
        }
        validateSingleEntryAmount(transactionType, amount);
    }

    public void validateTransferAmountRequested(BigDecimal amount) {
        validateTransferAmount(amount);
    }

    public LedgerTransaction recordSingleEntry(
            UUID transactionId,
            LedgerAccountRef wallet,
            UUID categoryId,
            TransactionType transactionType,
            Money money,
            LocalDate txnDate,
            String note,
            OffsetDateTime createdAt) {
        if (money == null) {
            throw new IllegalArgumentException("money is required");
        }
        validateRecordSingleEntry(transactionType, money.amount());
        return LedgerTransaction.singleWallet(
                transactionId,
                wallet,
                categoryId,
                transactionType,
                money,
                txnDate,
                note,
                createdAt);
    }

    public LedgerTransaction recordTransfer(
            UUID transactionId,
            LedgerAccountRef fromWallet,
            LedgerAccountRef toWallet,
            Money money,
            LocalDate txnDate,
            String note,
            OffsetDateTime createdAt) {
        if (money == null) {
            throw new IllegalArgumentException("money is required");
        }
        validateTransferPair(fromWallet, toWallet);
        validateTransferAmountRequested(money.amount());
        if (money.currency() != fromWallet.currency()) {
            throw new IllegalArgumentException("Transfer currency must match account currency");
        }
        return LedgerTransaction.transfer(
                transactionId,
                fromWallet,
                toWallet,
                money,
                txnDate,
                note,
                createdAt);
    }

    public SingleEntryMutation updateSingleEntry(
            PostedLedgerEntry currentEntry,
            LedgerAccountRef targetAccount,
            UUID nextCategoryId,
            TransactionType nextType,
            BigDecimal requestedAmount,
            Currency requestedCurrency,
            LocalDate requestedTxnDate,
            String requestedNote) {
        if (nextType == null || !nextType.isSingleWallet()) {
            throw new IllegalArgumentException("entryType must be INCOME, EXPENSE, ADJUSTMENT or OPENING_BALANCE");
        }

        Currency nextCurrency = requestedCurrency != null ? requestedCurrency : targetAccount.currency();
        if (nextCurrency != targetAccount.currency()) {
            throw new IllegalArgumentException("Entry currency must match account currency");
        }

        BigDecimal nextAmount = requestedAmount != null
                ? requestedAmount
                : (nextType == TransactionType.ADJUSTMENT ? currentEntry.amount() : currentEntry.amount().abs());
        validateSingleEntryAmount(nextType, nextAmount);

        LocalDate nextTxnDate = requestedTxnDate != null ? requestedTxnDate : currentEntry.txnDate();
        String nextNote = requestedNote != null ? requestedNote : currentEntry.note();
        EntryType nextEntryType = EntryType.fromTransactionType(nextType);

        PostedLedgerEntry updatedEntry = currentEntry.withMutation(
                targetAccount.id(),
                nextCategoryId,
                nextEntryType,
                nextEntryType.normalize(nextAmount),
                nextCurrency,
                nextTxnDate,
                nextNote);

        Set<UUID> affectedAccountIds = new LinkedHashSet<>();
        affectedAccountIds.add(currentEntry.accountId());
        affectedAccountIds.add(updatedEntry.accountId());
        Set<LocalDate> affectedTxnDates = new LinkedHashSet<>();
        affectedTxnDates.add(currentEntry.txnDate());
        affectedTxnDates.add(updatedEntry.txnDate());

        return new SingleEntryMutation(
                updatedEntry,
                affectedAccountIds,
                affectedTxnDates);
    }

    public TransferMutation updateTransfer(
            List<PostedLedgerEntry> transferEntries,
            LedgerAccountRef fromAccount,
            LedgerAccountRef toAccount,
            BigDecimal requestedAmount,
            LocalDate requestedTxnDate,
            String requestedNote) {
        TransferPair transferPair = resolveTransferPair(transferEntries);
        validateTransferPair(fromAccount, toAccount);

        BigDecimal nextAmount = requestedAmount != null ? requestedAmount : transferPair.transferOut().amount().abs();
        validateTransferAmount(nextAmount);
        LocalDate nextTxnDate = requestedTxnDate != null ? requestedTxnDate : transferPair.transferOut().txnDate();
        String nextNote = requestedNote != null ? requestedNote : transferPair.transferOut().note();

        PostedLedgerEntry updatedTransferOut = transferPair.transferOut().withMutation(
                fromAccount.id(),
                null,
                EntryType.TRANSFER_OUT,
                EntryType.TRANSFER_OUT.normalize(nextAmount),
                fromAccount.currency(),
                nextTxnDate,
                nextNote);
        PostedLedgerEntry updatedTransferIn = transferPair.transferIn().withMutation(
                toAccount.id(),
                null,
                EntryType.TRANSFER_IN,
                EntryType.TRANSFER_IN.normalize(nextAmount),
                toAccount.currency(),
                nextTxnDate,
                nextNote);

        Set<UUID> affectedAccountIds = new LinkedHashSet<>();
        affectedAccountIds.add(transferPair.transferOut().accountId());
        affectedAccountIds.add(transferPair.transferIn().accountId());
        affectedAccountIds.add(fromAccount.id());
        affectedAccountIds.add(toAccount.id());

        Set<LocalDate> affectedTxnDates = new LinkedHashSet<>();
        affectedTxnDates.add(transferPair.transferOut().txnDate());
        affectedTxnDates.add(transferPair.transferIn().txnDate());
        affectedTxnDates.add(nextTxnDate);

        return new TransferMutation(
                List.of(updatedTransferOut, updatedTransferIn),
                affectedAccountIds,
                affectedTxnDates);
    }

    public DeleteMutation deleteEntries(List<PostedLedgerEntry> entriesToDelete, OffsetDateTime deletedAt, UUID deleteBatchId) {
        if (entriesToDelete == null || entriesToDelete.isEmpty()) {
            throw new IllegalArgumentException("entries to delete are required");
        }

        Set<UUID> affectedAccountIds = new LinkedHashSet<>();
        Set<LocalDate> affectedTxnDates = new LinkedHashSet<>();
        List<PostedLedgerEntry> deletedEntries = entriesToDelete.stream()
                .peek(entry -> {
                    affectedAccountIds.add(entry.accountId());
                    affectedTxnDates.add(entry.txnDate());
                })
                .map(entry -> entry.markDeleted(deletedAt, deleteBatchId))
                .toList();

        return new DeleteMutation(deletedEntries, affectedAccountIds, affectedTxnDates);
    }

    private void validateTransferPair(LedgerAccountRef fromAccount, LedgerAccountRef toAccount) {
        if (fromAccount.id().equals(toAccount.id())) {
            throw new IllegalArgumentException("Cannot transfer to the same account");
        }
        if (fromAccount.currency() != toAccount.currency()) {
            throw new IllegalArgumentException("Transfer between different currencies is not supported");
        }
    }

    private TransferPair resolveTransferPair(List<PostedLedgerEntry> transferEntries) {
        if (transferEntries.size() != 2) {
            throw new IllegalArgumentException("Transfer entries are inconsistent");
        }

        PostedLedgerEntry transferOut = transferEntries.stream()
                .filter(candidate -> candidate.entryType() == EntryType.TRANSFER_OUT)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Transfer out entry not found"));
        PostedLedgerEntry transferIn = transferEntries.stream()
                .filter(candidate -> candidate.entryType() == EntryType.TRANSFER_IN)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Transfer in entry not found"));

        return new TransferPair(transferOut, transferIn);
    }

    private void validateSingleEntryAmount(TransactionType transactionType, BigDecimal amount) {
        if (amount == null) {
            throw new IllegalArgumentException("amount is required");
        }
        if (transactionType == TransactionType.ADJUSTMENT) {
            if (amount.signum() == 0) {
                throw new IllegalArgumentException("adjustment amount must be non-zero");
            }
            return;
        }
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
    }

    private void validateTransferAmount(BigDecimal amount) {
        if (amount == null) {
            throw new IllegalArgumentException("amount is required");
        }
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
    }

    public record SingleEntryMutation(
            PostedLedgerEntry updatedEntry,
            Set<UUID> affectedAccountIds,
            Set<LocalDate> affectedTxnDates) {
    }

    public record TransferMutation(
            List<PostedLedgerEntry> updatedEntries,
            Set<UUID> affectedAccountIds,
            Set<LocalDate> affectedTxnDates) {
    }

    public record DeleteMutation(
            List<PostedLedgerEntry> deletedEntries,
            Set<UUID> affectedAccountIds,
            Set<LocalDate> affectedTxnDates) {
    }

    private record TransferPair(PostedLedgerEntry transferOut, PostedLedgerEntry transferIn) {
    }
}
