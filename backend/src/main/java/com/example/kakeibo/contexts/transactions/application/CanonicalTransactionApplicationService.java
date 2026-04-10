package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.transactions.application.port.AccountCurrentBalancePort;
import com.example.kakeibo.contexts.transactions.application.port.CanonicalTransactionPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionAccountPort;
import com.example.kakeibo.contexts.transactions.application.port.TransactionCategoryPort;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import com.example.kakeibo.sharedkernel.domain.CategoryType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CanonicalTransactionApplicationService {

    private final TransactionAccountPort transactionAccountPort;
    private final TransactionCategoryPort transactionCategoryPort;
    private final CanonicalTransactionPort canonicalTransactionPort;
    private final AccountCurrentBalancePort accountCurrentBalancePort;
    private final TransactionCommandPort transactionCommandPort;

    public CanonicalTransactionApplicationService(
            TransactionAccountPort transactionAccountPort,
            TransactionCategoryPort transactionCategoryPort,
            CanonicalTransactionPort canonicalTransactionPort,
            AccountCurrentBalancePort accountCurrentBalancePort,
            TransactionCommandPort transactionCommandPort) {
        this.transactionAccountPort = transactionAccountPort;
        this.transactionCategoryPort = transactionCategoryPort;
        this.canonicalTransactionPort = canonicalTransactionPort;
        this.accountCurrentBalancePort = accountCurrentBalancePort;
        this.transactionCommandPort = transactionCommandPort;
    }

    @Transactional
    public TransactionCommandResult recordEntry(RecordEntryCommand command) {
        String commandKey = transactionCommandPort.normalizeCommandKey(command.commandKey());
        TransactionCommandResult existing = transactionCommandPort.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        ReadTransactionType type = normalizeManualType(command.entryType());
        TransactionAccountPort.AccountRef account = transactionAccountPort.requireOwned(command.userId(), command.accountId(), "Account not found");
        validateCurrency(account, command.currency());
        UUID categoryId = validateCategory(command.userId(), command.categoryId(), type);

        OffsetDateTime now = OffsetDateTime.now();
        CanonicalTransactionPort.StoredTransaction saved = canonicalTransactionPort.create(new CanonicalTransactionPort.NewTransaction(
                UUID.randomUUID(),
                command.userId(),
                account.id(),
                null,
                categoryId,
                type,
                positiveAmount(command.amount()),
                command.currency(),
                command.txnDate(),
                null,
                trim(command.note(), 500),
                "posted",
                true,
                null,
                now,
                now,
                null));
        applyEffects(null, saved, now);
        return transactionCommandPort.persist(
                command.userId(),
                "RECORD_TRANSACTION",
                commandKey,
                saved.id(),
                now);
    }

    @Transactional
    public TransactionCommandResult recordTransfer(RecordTransferCommand command) {
        String commandKey = transactionCommandPort.normalizeCommandKey(command.commandKey());
        TransactionCommandResult existing = transactionCommandPort.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        TransactionAccountPort.AccountRef fromAccount =
                transactionAccountPort.requireOwned(command.userId(), command.fromAccountId(), "From account not found");
        TransactionAccountPort.AccountRef toAccount =
                transactionAccountPort.requireOwned(command.userId(), command.toAccountId(), "To account not found");
        validateTransferAccounts(fromAccount, toAccount);

        OffsetDateTime now = OffsetDateTime.now();
        CanonicalTransactionPort.StoredTransaction saved = canonicalTransactionPort.create(new CanonicalTransactionPort.NewTransaction(
                UUID.randomUUID(),
                command.userId(),
                fromAccount.id(),
                toAccount.id(),
                null,
                ReadTransactionType.TRANSFER,
                positiveAmount(command.amount()),
                fromAccount.currency(),
                command.txnDate(),
                null,
                trim(command.note(), 500),
                "posted",
                true,
                null,
                now,
                now,
                null));
        applyEffects(null, saved, now);
        return transactionCommandPort.persist(
                command.userId(),
                "RECORD_TRANSFER",
                commandKey,
                saved.id(),
                now);
    }

    @Transactional
    public TransactionCommandResult updateEntry(UpdateEntryCommand command) {
        String commandKey = transactionCommandPort.normalizeCommandKey(command.commandKey());
        TransactionCommandResult existing = transactionCommandPort.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        CanonicalTransactionPort.StoredTransaction current = canonicalTransactionPort.findActiveById(command.userId(), command.transactionId())
                .orElseThrow(() -> new NotFoundException("Transaction not found"));

        ReadTransactionType nextType = resolveNextType(command, current);
        UUID accountId = command.accountId() != null ? command.accountId() : current.accountId();
        TransactionAccountPort.AccountRef account = transactionAccountPort.requireOwned(command.userId(), accountId, "Account not found");

        UUID toAccountId = nextType == ReadTransactionType.TRANSFER
                ? (command.toAccountId() != null ? command.toAccountId() : current.toAccountId())
                : null;
        if (nextType == ReadTransactionType.TRANSFER) {
            if (toAccountId == null) {
                throw new IllegalArgumentException("toAccountId is required for transfer");
            }
            TransactionAccountPort.AccountRef toAccount =
                    transactionAccountPort.requireOwned(command.userId(), toAccountId, "To account not found");
            validateTransferAccounts(account, toAccount);
        } else {
            validateCurrency(account, command.currency() != null ? command.currency() : current.currency());
        }

        UUID categoryId = nextType == ReadTransactionType.TRANSFER
                ? null
                : validateCategory(
                        command.userId(),
                        command.categoryId() != null ? command.categoryId() : current.categoryId(),
                        nextType);

        BigDecimal amount = command.amount() != null ? positiveAmount(command.amount()) : current.amount();
        Currency currency = command.currency() != null ? command.currency() : current.currency();
        LocalDate txnDate = command.txnDate() != null ? command.txnDate() : current.txnDate();
        String note = command.note() != null ? trim(command.note(), 500) : current.note();
        OffsetDateTime now = OffsetDateTime.now();

        CanonicalTransactionPort.StoredTransaction updated = canonicalTransactionPort.update(new CanonicalTransactionPort.StoredTransaction(
                current.id(),
                current.userId(),
                account.id(),
                toAccountId,
                categoryId,
                nextType,
                amount,
                currency,
                txnDate,
                current.counterpartyName(),
                note,
                current.postingStatus(),
                true,
                current.idempotencyKey(),
                current.createdAt(),
                now,
                null));
        applyEffects(current, updated, now);
        return transactionCommandPort.persist(
                command.userId(),
                "UPDATE_TRANSACTION",
                commandKey,
                updated.id(),
                now);
    }

    @Transactional
    public void deleteEntry(DeleteEntryCommand command) {
        String commandKey = transactionCommandPort.normalizeCommandKey(command.commandKey());
        TransactionCommandResult existing = transactionCommandPort.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return;
        }

        CanonicalTransactionPort.StoredTransaction current = canonicalTransactionPort.findActiveById(command.userId(), command.transactionId())
                .orElseThrow(() -> new NotFoundException("Transaction not found"));
        OffsetDateTime now = OffsetDateTime.now();
        CanonicalTransactionPort.StoredTransaction deleted = canonicalTransactionPort.update(new CanonicalTransactionPort.StoredTransaction(
                current.id(),
                current.userId(),
                current.accountId(),
                current.toAccountId(),
                current.categoryId(),
                current.type(),
                current.amount(),
                current.currency(),
                current.txnDate(),
                current.counterpartyName(),
                current.note(),
                current.postingStatus(),
                current.userEdited(),
                current.idempotencyKey(),
                current.createdAt(),
                now,
                now));
        applyEffects(current, null, now);
        transactionCommandPort.persist(
                command.userId(),
                "DELETE_TRANSACTION",
                commandKey,
                deleted.id(),
                now);
    }

    @Transactional
    public UUID create(TransactionCreateCommand command) {
        TransactionAccountPort.AccountRef account = transactionAccountPort.requireOwned(command.userId(), command.accountId(), "Account not found");
        if (command.type() == ReadTransactionType.TRANSFER) {
            if (command.toAccountId() == null) {
                throw new IllegalArgumentException("toAccountId is required for transfer");
            }
            TransactionAccountPort.AccountRef toAccount =
                    transactionAccountPort.requireOwned(command.userId(), command.toAccountId(), "To account not found");
            validateTransferAccounts(account, toAccount);
        } else {
            validateCurrency(account, command.currency());
        }
        UUID categoryId = command.type() == ReadTransactionType.TRANSFER
                ? null
                : validateCategory(command.userId(), command.categoryId(), command.type());

        if (command.idempotencyKey() != null) {
            CanonicalTransactionPort.StoredTransaction existing =
                    canonicalTransactionPort.findByUserIdAndIdempotencyKey(command.userId(), command.idempotencyKey()).orElse(null);
            if (existing != null) {
                return existing.id();
            }
        }

        OffsetDateTime now = command.acceptedAt() != null ? command.acceptedAt() : OffsetDateTime.now();
        CanonicalTransactionPort.StoredTransaction saved = canonicalTransactionPort.create(new CanonicalTransactionPort.NewTransaction(
                UUID.randomUUID(),
                command.userId(),
                account.id(),
                command.toAccountId(),
                categoryId,
                command.type(),
                positiveAmount(command.amount()),
                command.currency(),
                command.txnDate(),
                trim(command.counterpartyName(), 255),
                trim(command.note(), 500),
                command.postingStatus() != null ? command.postingStatus() : "posted",
                command.userEdited(),
                command.idempotencyKey(),
                now,
                now,
                null));
        if (command.sourceMetadata() != null) {
            canonicalTransactionPort.upsertSourceMetadata(new CanonicalTransactionPort.SourceMetadata(
                    saved.id(),
                    command.sourceMetadata().sourceType(),
                    command.sourceMetadata().provider(),
                    command.sourceMetadata().providerAccountRef(),
                    command.sourceMetadata().providerTransactionId(),
                    command.sourceMetadata().providerPendingId(),
                    command.sourceMetadata().importSessionId(),
                    command.sourceMetadata().sourceFileHash(),
                    command.sourceMetadata().sourceRowHash(),
                    command.sourceMetadata().dedupeKey(),
                    command.sourceMetadata().rawPayloadJson(),
                    command.sourceMetadata().firstSeenAt() != null ? command.sourceMetadata().firstSeenAt() : now,
                    command.sourceMetadata().lastSeenAt() != null ? command.sourceMetadata().lastSeenAt() : now));
        }
        applyEffects(null, saved, now);
        return saved.id();
    }

    private UUID validateCategory(UUID userId, UUID categoryId, ReadTransactionType type) {
        if (categoryId == null) {
            return null;
        }
        TransactionCategoryPort.OwnedCategory category = transactionCategoryPort.requireOwned(userId, categoryId);
        CategoryType categoryType = category.type();
        if (type == ReadTransactionType.EXPENSE && categoryType == CategoryType.INCOME) {
            throw new IllegalArgumentException("Category type mismatch");
        }
        if (type == ReadTransactionType.INCOME && categoryType == CategoryType.EXPENSE) {
            throw new IllegalArgumentException("Category type mismatch");
        }
        return category.id();
    }

    private void validateTransferAccounts(TransactionAccountPort.AccountRef fromAccount, TransactionAccountPort.AccountRef toAccount) {
        if (fromAccount.id().equals(toAccount.id())) {
            throw new IllegalArgumentException("Transfer accounts must be different");
        }
        if (fromAccount.currency() != toAccount.currency()) {
            throw new IllegalArgumentException("Transfer currency must match both accounts");
        }
    }

    private void validateCurrency(TransactionAccountPort.AccountRef account, Currency currency) {
        if (currency != null && account.currency() != currency) {
            throw new IllegalArgumentException("Account currency must match transaction currency");
        }
    }

    private ReadTransactionType normalizeManualType(TransactionType type) {
        if (type == null) {
            throw new IllegalArgumentException("entryType is required");
        }
        return switch (type) {
            case INCOME -> ReadTransactionType.INCOME;
            case EXPENSE -> ReadTransactionType.EXPENSE;
            default -> throw new IllegalArgumentException("entryType must be INCOME or EXPENSE");
        };
    }

    private ReadTransactionType resolveNextType(UpdateEntryCommand command, CanonicalTransactionPort.StoredTransaction current) {
        if (command.entryType() == null) {
            return current.type();
        }
        return switch (command.entryType()) {
            case INCOME -> ReadTransactionType.INCOME;
            case EXPENSE -> ReadTransactionType.EXPENSE;
            case TRANSFER -> ReadTransactionType.TRANSFER;
            default -> throw new IllegalArgumentException("entryType must be INCOME, EXPENSE or TRANSFER");
        };
    }

    private BigDecimal positiveAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
        return amount.abs();
    }

    private void applyEffects(
            CanonicalTransactionPort.StoredTransaction before,
            CanonicalTransactionPort.StoredTransaction after,
            OffsetDateTime updatedAt) {
        if (before != null) {
            applyImpact(before, true, updatedAt);
        }
        if (after != null) {
            applyImpact(after, false, updatedAt);
        }
    }

    private void applyImpact(CanonicalTransactionPort.StoredTransaction transaction, boolean reverse, OffsetDateTime updatedAt) {
        BigDecimal amount = reverse ? transactionImpact(transaction).negate() : transactionImpact(transaction);
        accountCurrentBalancePort.applyDelta(transaction.accountId(), amount, updatedAt);
        if (transaction.type() == ReadTransactionType.TRANSFER && transaction.toAccountId() != null) {
            BigDecimal mirrorAmount = reverse ? transaction.amount().negate() : transaction.amount();
            accountCurrentBalancePort.applyDelta(transaction.toAccountId(), mirrorAmount, updatedAt);
        }
    }

    private BigDecimal transactionImpact(CanonicalTransactionPort.StoredTransaction transaction) {
        return switch (transaction.type()) {
            case INCOME -> transaction.amount();
            case EXPENSE, TRANSFER -> transaction.amount().negate();
        };
    }

    private String trim(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    public record TransactionCreateCommand(
            UUID userId,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            ReadTransactionType type,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            String counterpartyName,
            String note,
            String postingStatus,
            boolean userEdited,
            String idempotencyKey,
            OffsetDateTime acceptedAt,
            SourceMetadataCommand sourceMetadata) {
    }

    public record SourceMetadataCommand(
            String sourceType,
            String provider,
            String providerAccountRef,
            String providerTransactionId,
            String providerPendingId,
            UUID importSessionId,
            String sourceFileHash,
            String sourceRowHash,
            String dedupeKey,
            String rawPayloadJson,
            OffsetDateTime firstSeenAt,
            OffsetDateTime lastSeenAt) {
    }
}
