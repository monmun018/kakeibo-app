package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountArchivedException;
import kakeibo.contexts.ledger.account.application.AccountBalanceUpdater;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.Transaction;
import kakeibo.contexts.ledger.transaction.domain.TransactionRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.contexts.ledger.transaction.domain.TransactionWriteFactRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionWriteFacts;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates transaction aggregates and the independently persisted effects of each mutation. */
@Service
public class TransactionCommandService
        implements TransactionCommands,
                ImportedTransactionValidator,
                ImportedTransactionTargetResolver {

    // Persisted source-mode codes controlling whether bank-imported fields are locked or editable.
    private static final short SOURCE_MODE_STRICT = 1;
    private static final short SOURCE_MODE_FLEXIBLE = 2;

    private final AccountRepository accounts;
    private final CategoryRepository categories;
    private final TransactionWriteFactRepository writeFacts;
    private final TransactionRepository transactions;
    private final TransactionSourceRepository sources;
    private final AccountBalanceUpdater balances;
    private final TransactionCommandLog commandLog;
    private final TransactionEvents events;
    private final ApplicationEventPublisher applicationEvents;
    private final Clock clock;
    private final UuidGenerator ids;

    /** Creates the Ledger write boundary with persistence, side-effect, time, and identity owners. */
    public TransactionCommandService(
            AccountRepository accounts,
            CategoryRepository categories,
            TransactionWriteFactRepository writeFacts,
            TransactionRepository transactions,
            TransactionSourceRepository sources,
            AccountBalanceUpdater balances,
            TransactionCommandLog commandLog,
            TransactionEvents events,
            Clock clock,
            UuidGenerator ids) {
        this(
                accounts,
                categories,
                writeFacts,
                transactions,
                sources,
                balances,
                commandLog,
                events,
                event -> {},
                clock,
                ids);
    }

    /**
     * Creates the Ledger write boundary with persistence, outbox, in-transaction event publisher,
     * time, and identity owners.
     */
    @Autowired
    public TransactionCommandService(
            AccountRepository accounts,
            CategoryRepository categories,
            TransactionWriteFactRepository writeFacts,
            TransactionRepository transactions,
            TransactionSourceRepository sources,
            AccountBalanceUpdater balances,
            TransactionCommandLog commandLog,
            TransactionEvents events,
            ApplicationEventPublisher applicationEvents,
            Clock clock,
            UuidGenerator ids) {
        this.accounts = accounts;
        this.categories = categories;
        this.writeFacts = writeFacts;
        this.transactions = transactions;
        this.sources = sources;
        this.balances = balances;
        this.commandLog = commandLog;
        this.events = events;
        this.applicationEvents = applicationEvents != null ? applicationEvents : event -> {};
        this.clock = clock;
        this.ids = ids;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public TransactionCommandResult recordEntry(RecordEntryCommand command) {
        String commandKey = commandLog.normalizeCommandKey(command.commandKey());
        TransactionCommandResult existing = commandLog.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        lockAccounts(command.userId(), command.accountId());
        existing = commandLog.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }
        WalletAccount account = accounts.requireOwned(command.userId(), command.accountId());
        if (account.isArchived()) {
            throw new AccountArchivedException(account.id());
        }
        Category category = requireCategory(command.userId(), command.categoryId());
        OffsetDateTime now = OffsetDateTime.now(clock);
        Transaction transaction =
                Transaction.recordEntry(
                        ids.generate(),
                        command.userId(),
                        account.id(),
                        category == null ? null : category.id(),
                        category == null ? null : category.type(),
                        command.entryType(),
                        new Money(command.amount(), command.currency()),
                        account.currency(),
                        command.txnDate(),
                        null,
                        command.note(),
                        PostingStatus.POSTED,
                        true,
                        now);
        Transaction saved = transactions.save(transaction);
        balances.apply(saved.balanceImpact(), now);
        emitBudgetImpactIfExpense(saved, now);
        publishReportRebuild(command.userId(), saved.transactionDate());
        return commandLog.record(command.userId(), "RECORD_TRANSACTION", commandKey, saved.id(), now);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public TransactionCommandResult recordTransfer(RecordTransferCommand command) {
        String commandKey = commandLog.normalizeCommandKey(command.commandKey());
        TransactionCommandResult existing = commandLog.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        lockAccounts(command.userId(), command.fromAccountId(), command.toAccountId());
        existing = commandLog.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }
        WalletAccount fromAccount = accounts.requireOwned(command.userId(), command.fromAccountId());
        WalletAccount toAccount = accounts.requireOwned(command.userId(), command.toAccountId());
        if (fromAccount.isArchived()) {
            throw new AccountArchivedException(fromAccount.id());
        }
        if (toAccount.isArchived()) {
            throw new AccountArchivedException(toAccount.id());
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        Transaction transaction =
                Transaction.recordTransfer(
                        ids.generate(),
                        command.userId(),
                        fromAccount.id(),
                        fromAccount.currency(),
                        toAccount.id(),
                        toAccount.currency(),
                        new Money(command.amount(), fromAccount.currency()),
                        command.txnDate(),
                        command.note(),
                        PostingStatus.POSTED,
                        now);
        Transaction saved = transactions.save(transaction);
        if (command.source() != null) {
            sources.upsert(saved.id(), defaultSourceTimes(command.source(), now));
        }
        balances.apply(saved.balanceImpact(), now);
        publishReportRebuild(command.userId(), saved.transactionDate());
        return commandLog.record(command.userId(), "RECORD_TRANSFER", commandKey, saved.id(), now);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public TransactionCommandResult updateEntry(UpdateEntryCommand command) {
        String commandKey = commandLog.normalizeCommandKey(command.commandKey());
        TransactionCommandResult existing = commandLog.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        Transaction current =
                transactions
                        .findActive(command.userId(), command.transactionId())
                        .orElseThrow(() -> new NotFoundException("Transaction not found"));

        lockAccounts(
                command.userId(),
                current.accountId(),
                current.toAccountId(),
                command.accountId(),
                command.toAccountId());
        existing = commandLog.existingResult(command.userId(), commandKey);
        if (existing != null) {
            return existing;
        }

        WalletAccount currentAccount = accounts.requireOwned(command.userId(), current.accountId());
        if (currentAccount.isArchived()) {
            throw new AccountArchivedException(currentAccount.id());
        }
        if (current.toAccountId() != null) {
            WalletAccount currentToAccount =
                    accounts.requireOwned(command.userId(), current.toAccountId());
            if (currentToAccount.isArchived()) {
                throw new AccountArchivedException(currentToAccount.id());
            }
        }

        TransactionType nextType = command.entryType() == null ? current.type() : command.entryType();
        UUID accountId = command.accountId() == null ? current.accountId() : command.accountId();
        WalletAccount account =
                accountId.equals(currentAccount.id())
                        ? currentAccount
                        : accounts.requireOwned(command.userId(), accountId);
        if (account.isArchived()) {
            throw new AccountArchivedException(account.id());
        }
        UUID toAccountId =
                nextType == TransactionType.TRANSFER
                        ? (command.toAccountId() == null ? current.toAccountId() : command.toAccountId())
                        : null;
        WalletAccount toAccount =
                toAccountId == null ? null : accounts.requireOwned(command.userId(), toAccountId);
        if (toAccount != null && toAccount.isArchived()) {
            throw new AccountArchivedException(toAccount.id());
        }
        UUID categoryId =
                nextType == TransactionType.TRANSFER
                        ? null
                        : (command.categoryId() == null ? current.categoryId() : command.categoryId());
        Category category = requireCategory(command.userId(), categoryId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        Transaction updated =
                current.update(
                        account.id(),
                        account.currency(),
                        toAccount == null ? null : toAccount.id(),
                        toAccount == null ? null : toAccount.currency(),
                        category == null ? null : category.id(),
                        category == null ? null : category.type(),
                        nextType,
                        command.amount(),
                        command.currency(),
                        command.txnDate(),
                        command.note(),
                        now);

        Optional<TransactionSource> sourceOpt = sources.find(current.id());
        if (sourceOpt.isPresent()) {
            TransactionSource src = sourceOpt.get();
            if (src.providerCode() != null
                    && src.sourceMode() != null
                    && src.sourceMode() == SOURCE_MODE_STRICT) {
                boolean fieldsChanged =
                        (command.txnDate() != null && !command.txnDate().equals(current.transactionDate()))
                                || (command.amount() != null
                                        && command.amount().compareTo(current.money().amount()) != 0)
                                || (command.currency() != null
                                        && !command.currency().equals(current.money().currency()))
                                || (command.entryType() != null && command.entryType() != current.type())
                                || (command.accountId() != null
                                        && !command.accountId().equals(current.accountId()));
                if (fieldsChanged) {
                    if (!command.confirmSourceUnlock()) {
                        throw new IllegalArgumentException(
                                "SOURCE_FIELD_LOCKED: Bank-imported transaction fields are locked in STRICT mode. Confirm unlock to edit.");
                    }
                    sources.upsert(current.id(), src.withSourceMode(SOURCE_MODE_FLEXIBLE));
                }
            }
        }

        Transaction saved = transactions.save(updated);
        balances.apply(current.balanceImpact().reverse(), now);
        balances.apply(saved.balanceImpact(), now);
        emitBudgetImpactOnUpdate(current, saved, now);
        publishReportRebuild(command.userId(), current.transactionDate(), saved.transactionDate());
        return commandLog.record(command.userId(), "UPDATE_TRANSACTION", commandKey, saved.id(), now);
    }

    /**
     * Resets source-controlled transaction fields using the current account and delegates to the
     * full reset contract.
     */
    @Transactional
    public UUID resetTransactionFromSource(
            UUID userId,
            UUID transactionId,
            LocalDate rawDate,
            BigDecimal rawAmount,
            TransactionType baseType,
            String rawCounterparty,
            String rawDescription) {
        return resetTransactionFromSource(
                userId, transactionId, null, rawDate, rawAmount, baseType, rawCounterparty, rawDescription);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public UUID resetImportedTransaction(ResetImportedTransactionCommand command) {
        return resetTransactionFromSource(
                command.userId(),
                command.transactionId(),
                command.sourceAccountId(),
                command.transactionDate(),
                command.amount(),
                command.baseType(),
                command.counterpartyName(),
                command.description());
    }

    /**
     * Restores source-controlled fields of an imported transaction, optionally moves it back to
     * {@code sourceAccountId}, and resets its source mode to {@code STRICT}.
     *
     * <p>When {@code baseType} is {@code INCOME}, the transaction becomes an income entry keeping its
     * existing category only if it is an owned {@code INCOME} category. Otherwise, an existing
     * {@code TRANSFER} stays a transfer only when its destination account differs from the restored
     * source account and shares the same currency; in all other cases it is normalized to an {@code
     * EXPENSE}, retaining its category only if it is an owned {@code EXPENSE} category. Any non-blank
     * user note is preserved; otherwise {@code rawDescription} is used.
     */
    @Transactional
    public UUID resetTransactionFromSource(
            UUID userId,
            UUID transactionId,
            UUID sourceAccountId,
            LocalDate rawDate,
            BigDecimal rawAmount,
            TransactionType baseType,
            String rawCounterparty,
            String rawDescription) {
        Transaction current =
                transactions
                        .findActive(userId, transactionId)
                        .orElseThrow(() -> new NotFoundException("Transaction not found"));
        lockAccounts(userId, current.accountId(), current.toAccountId(), sourceAccountId);
        WalletAccount currentAccount = accounts.requireOwned(userId, current.accountId());
        if (currentAccount.isArchived()) {
            throw new AccountArchivedException(currentAccount.id());
        }
        if (current.toAccountId() != null) {
            WalletAccount currentToAccount = accounts.requireOwned(userId, current.toAccountId());
            if (currentToAccount.isArchived()) {
                throw new AccountArchivedException(currentToAccount.id());
            }
        }
        UUID restoredAccountId = sourceAccountId != null ? sourceAccountId : current.accountId();
        WalletAccount account =
                restoredAccountId.equals(currentAccount.id())
                        ? currentAccount
                        : accounts.requireOwned(userId, restoredAccountId);
        if (account.isArchived()) {
            throw new AccountArchivedException(account.id());
        }
        OffsetDateTime now = OffsetDateTime.now(clock);

        ResetTarget target = resolveResetTarget(userId, current, account, baseType);
        TransactionType targetType = target.type();
        UUID targetToAccountId = target.toAccountId();
        Currency targetToAccountCurrency = target.toAccountCurrency();
        UUID targetCategoryId = target.categoryId();
        CategoryType targetCategoryType = target.categoryType();

        String preservedNote =
                current.note() != null && !current.note().isBlank() ? current.note() : rawDescription;

        Transaction updated =
                current.update(
                        restoredAccountId,
                        account.currency(),
                        targetToAccountId,
                        targetToAccountCurrency,
                        targetCategoryId,
                        targetCategoryType,
                        targetType,
                        rawAmount,
                        account.currency(),
                        rawDate,
                        preservedNote,
                        now);
        if (rawCounterparty != null) {
            updated = updated.withCounterparty(rawCounterparty);
        }
        Transaction saved = transactions.save(updated);
        balances.apply(current.balanceImpact().reverse(), now);
        balances.apply(saved.balanceImpact(), now);
        emitBudgetImpactOnUpdate(current, saved, now);
        publishReportRebuild(userId, current.transactionDate(), saved.transactionDate());

        Optional<TransactionSource> sourceOpt = sources.find(saved.id());
        if (sourceOpt.isPresent()) {
            TransactionSource src = sourceOpt.get();
            sources.upsert(saved.id(), src.withSourceMode(SOURCE_MODE_STRICT));
        }
        return saved.id();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public void deleteEntry(DeleteEntryCommand command) {
        String commandKey = commandLog.normalizeCommandKey(command.commandKey());
        if (commandLog.existingResult(command.userId(), commandKey) != null) {
            return;
        }

        Transaction current =
                transactions
                        .findActive(command.userId(), command.transactionId())
                        .orElseThrow(() -> new NotFoundException("Transaction not found"));
        lockAccounts(command.userId(), current.accountId(), current.toAccountId());
        if (commandLog.existingResult(command.userId(), commandKey) != null) {
            return;
        }
        WalletAccount currentAccount = accounts.requireOwned(command.userId(), current.accountId());
        if (currentAccount.isArchived()) {
            throw new AccountArchivedException(currentAccount.id());
        }
        if (current.toAccountId() != null) {
            WalletAccount currentToAccount =
                    accounts.requireOwned(command.userId(), current.toAccountId());
            if (currentToAccount.isArchived()) {
                throw new AccountArchivedException(currentToAccount.id());
            }
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        Transaction deleted = transactions.save(current.delete(now));
        balances.apply(current.balanceImpact().reverse(), now);
        events.append(new TransactionDeletedV1(ids.generate(), deleted.id(), command.userId(), now));
        emitBudgetImpactIfExpense(current, now);
        publishReportRebuild(command.userId(), current.transactionDate());
        commandLog.record(command.userId(), "DELETE_TRANSACTION", commandKey, deleted.id(), now);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public UUID recordImportedTransaction(RecordImportedTransactionCommand command) {
        if (command.idempotencyKey() != null) {
            Transaction existing =
                    transactions
                            .findByIdempotencyKey(command.userId(), command.idempotencyKey())
                            .orElse(null);
            if (existing != null) {
                return existing.id();
            }
        }

        OffsetDateTime acceptedAt =
                command.acceptedAt() != null ? command.acceptedAt() : OffsetDateTime.now(clock);
        TransactionWriteFacts facts =
                writeFacts.lockOwned(command.userId(), command.accountId(), command.categoryId());
        if (command.idempotencyKey() != null) {
            Transaction existing =
                    transactions
                            .findByIdempotencyKey(command.userId(), command.idempotencyKey())
                            .orElse(null);
            if (existing != null) {
                return existing.id();
            }
        }
        return persistImportedTransaction(command, acceptedAt, facts);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public UUID recordCategorizedImportedTransaction(
            RecordCategorizedImportedTransactionCommand command) {
        if (command.idempotencyKey() != null) {
            Transaction existing =
                    transactions
                            .findByIdempotencyKey(command.userId(), command.idempotencyKey())
                            .orElse(null);
            if (existing != null) {
                return existing.id();
            }
        }
        OffsetDateTime acceptedAt =
                command.acceptedAt() != null ? command.acceptedAt() : OffsetDateTime.now(clock);
        TransactionWriteFacts facts =
                writeFacts.lockOwned(command.userId(), command.accountId(), command.categoryId());
        if (command.idempotencyKey() != null) {
            Transaction existing =
                    transactions
                            .findByIdempotencyKey(command.userId(), command.idempotencyKey())
                            .orElse(null);
            if (existing != null) {
                return existing.id();
            }
        }
        TransactionType type =
                facts.categoryType() == CategoryType.INCOME
                        ? TransactionType.INCOME
                        : TransactionType.EXPENSE;
        RecordImportedTransactionCommand resolved =
                new RecordImportedTransactionCommand(
                        command.userId(),
                        facts.accountId(),
                        facts.categoryId(),
                        type,
                        new Money(command.amount(), facts.accountCurrency()),
                        command.transactionDate(),
                        command.counterpartyName(),
                        command.note(),
                        PostingStatus.POSTED,
                        command.userEdited(),
                        command.idempotencyKey(),
                        acceptedAt,
                        toTransactionSource(command.source()));
        return persistImportedTransaction(resolved, acceptedAt, facts);
    }

    /** Persists a fully resolved imported aggregate and applies source and balance side effects. */
    private UUID persistImportedTransaction(
            RecordImportedTransactionCommand command,
            OffsetDateTime acceptedAt,
            TransactionWriteFacts facts) {
        Transaction transaction =
                reconstituteImportedTransaction(
                        command,
                        acceptedAt,
                        facts.accountId(),
                        facts.accountCurrency(),
                        facts.categoryId(),
                        facts.categoryType());
        Transaction saved = transactions.save(transaction);
        if (command.source() != null) {
            sources.upsert(saved.id(), defaultSourceTimes(command.source(), acceptedAt));
        }
        balances.apply(saved.balanceImpact(), acceptedAt);
        emitBudgetImpactIfExpense(saved, acceptedAt);
        publishReportRebuild(command.userId(), saved.transactionDate());
        return saved.id();
    }

    /** Converts application-boundary source details to Ledger-owned provenance. */
    private TransactionSource toTransactionSource(
            RecordCategorizedImportedTransactionCommand.SourceDetails source) {
        if (source == null) {
            return null;
        }
        return new TransactionSource(
                source.sourceType(),
                source.provider(),
                source.providerAccountRef(),
                source.providerTransactionId(),
                source.providerPendingId(),
                source.importSessionId(),
                source.sourceFileHash(),
                source.sourceRowHash(),
                source.dedupeKey(),
                source.rawPayloadJson(),
                source.firstSeenAt(),
                source.lastSeenAt());
    }

    /** Locks every account touched by one mutation in deterministic order. */
    private void lockAccounts(UUID userId, UUID... accountIds) {
        List<UUID> sortedIds =
                Arrays.stream(accountIds).filter(Objects::nonNull).distinct().sorted().toList();
        accounts.lockAccountsForUpdate(userId, sortedIds);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public void validate(ValidateImportedTransactionCommand command) {
        OffsetDateTime validatedAt = OffsetDateTime.now(clock);
        prepareImportedTransaction(
                new RecordImportedTransactionCommand(
                        command.userId(),
                        command.accountId(),
                        command.categoryId(),
                        command.type(),
                        command.money(),
                        command.transactionDate(),
                        null,
                        null,
                        command.postingStatus(),
                        false,
                        null,
                        validatedAt,
                        null),
                validatedAt);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public ImportedTransactionTarget resolve(UUID userId, UUID accountId, UUID categoryId) {
        WalletAccount account = accounts.requireOwned(userId, accountId);
        Category category = requireCategory(userId, categoryId);
        return new ImportedTransactionTarget(
                account.id(),
                account.currency(),
                category == null ? null : category.id(),
                category == null ? null : category.type());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public void validateCategory(ValidateTransactionCategoryCommand command) {
        requireCategory(command.userId(), command.categoryId());
    }

    /** Resolves normal owned relationship facts for the read-only validation capability. */
    private Transaction prepareImportedTransaction(
            RecordImportedTransactionCommand command, OffsetDateTime acceptedAt) {
        WalletAccount account = accounts.requireOwned(command.userId(), command.accountId());
        Category category = requireCategory(command.userId(), command.categoryId());
        return reconstituteImportedTransaction(
                command,
                acceptedAt,
                account.id(),
                account.currency(),
                category == null ? null : category.id(),
                category == null ? null : category.type());
    }

    /** Builds imported aggregate state from relationship facts resolved for the current operation. */
    private Transaction reconstituteImportedTransaction(
            RecordImportedTransactionCommand command,
            OffsetDateTime acceptedAt,
            UUID accountId,
            Currency accountCurrency,
            UUID categoryId,
            CategoryType categoryType) {
        return Transaction.reconstitute(
                ids.generate(),
                command.userId(),
                accountId,
                accountCurrency,
                null,
                null,
                categoryId,
                categoryType,
                command.type(),
                command.money(),
                command.transactionDate(),
                command.counterpartyName(),
                command.note(),
                command.postingStatus() != null ? command.postingStatus() : PostingStatus.POSTED,
                command.userEdited(),
                command.idempotencyKey(),
                acceptedAt,
                acceptedAt,
                null);
    }

    /** Resolves optional category ownership while retaining the stable not-found response. */
    private Category requireCategory(UUID userId, UUID categoryId) {
        if (categoryId == null) {
            return null;
        }
        return categories
                .findOwned(userId, categoryId)
                .orElseThrow(() -> new NotFoundException("Category not found"));
    }

    /** Fills absent source observation timestamps while preserving extended provenance fields. */
    private TransactionSource defaultSourceTimes(
            TransactionSource source, OffsetDateTime acceptedAt) {
        return new TransactionSource(
                source.sourceType(),
                source.provider(),
                source.providerAccountRef(),
                source.providerTransactionId(),
                source.providerPendingId(),
                source.importSessionId(),
                source.sourceFileHash(),
                source.sourceRowHash(),
                source.dedupeKey(),
                source.rawPayloadJson(),
                source.firstSeenAt() != null ? source.firstSeenAt() : acceptedAt,
                source.lastSeenAt() != null ? source.lastSeenAt() : acceptedAt,
                source.providerCode(),
                source.sourceDocumentRef(),
                source.sourceMode());
    }

    /** Emits a budget impact event if the transaction is an expense with an associated category. */
    private void emitBudgetImpactIfExpense(Transaction transaction, OffsetDateTime occurredAt) {
        if (transaction.type() != TransactionType.EXPENSE || transaction.categoryId() == null) {
            return;
        }

        String month = YearMonth.from(transaction.transactionDate()).toString();
        List<AffectedBudgetPeriodV1> periods =
                List.of(new AffectedBudgetPeriodV1(transaction.categoryId(), month));

        events.append(
                new TransactionBudgetImpactChangedV1(
                        ids.generate(), transaction.id(), transaction.userId(), periods, occurredAt));
    }

    /**
     * Emits a budget impact event containing the sorted unique union of affected periods across an
     * update.
     */
    private void emitBudgetImpactOnUpdate(
            Transaction current, Transaction updated, OffsetDateTime occurredAt) {
        List<AffectedBudgetPeriodV1> periods = new ArrayList<>();
        if (current.type() == TransactionType.EXPENSE && current.categoryId() != null) {
            periods.add(
                    new AffectedBudgetPeriodV1(
                            current.categoryId(), YearMonth.from(current.transactionDate()).toString()));
        }
        if (updated.type() == TransactionType.EXPENSE && updated.categoryId() != null) {
            periods.add(
                    new AffectedBudgetPeriodV1(
                            updated.categoryId(), YearMonth.from(updated.transactionDate()).toString()));
        }

        if (periods.isEmpty()) {
            return;
        }

        List<AffectedBudgetPeriodV1> sortedUnique =
                periods.stream()
                        .distinct()
                        .sorted(
                                Comparator.comparing(AffectedBudgetPeriodV1::categoryId)
                                        .thenComparing(AffectedBudgetPeriodV1::month))
                        .toList();

        events.append(
                new TransactionBudgetImpactChangedV1(
                        ids.generate(), updated.id(), updated.userId(), sortedUnique, occurredAt));
    }

    /** Resolves target type, transfer destination, and compatible category when resetting a source transaction. */
    private ResetTarget resolveResetTarget(
            UUID userId,
            Transaction current,
            WalletAccount restoredAccount,
            TransactionType baseType) {
        if (baseType == TransactionType.INCOME) {
            UUID incomeCategoryId =
                    resolveCompatibleCategoryId(userId, current.categoryId(), CategoryType.INCOME);
            return new ResetTarget(
                    TransactionType.INCOME,
                    null,
                    null,
                    incomeCategoryId,
                    incomeCategoryId != null ? CategoryType.INCOME : null);
        }

        if (current.type() == TransactionType.TRANSFER
                && current.toAccountId() != null
                && !current.toAccountId().equals(restoredAccount.id())) {
            WalletAccount targetAccount = accounts.requireOwned(userId, current.toAccountId());
            if (targetAccount.isArchived()) {
                throw new AccountArchivedException(targetAccount.id());
            }
            if (targetAccount.currency() == restoredAccount.currency()) {
                return new ResetTarget(
                        TransactionType.TRANSFER, targetAccount.id(), targetAccount.currency(), null, null);
            }
        }

        UUID expenseCategoryId =
                resolveCompatibleCategoryId(userId, current.categoryId(), CategoryType.EXPENSE);
        return new ResetTarget(
                TransactionType.EXPENSE,
                null,
                null,
                expenseCategoryId,
                expenseCategoryId != null ? CategoryType.EXPENSE : null);
    }

    /** Retains {@code categoryId} only when it is owned by {@code userId} and matches {@code expectedType}. */
    private UUID resolveCompatibleCategoryId(UUID userId, UUID categoryId, CategoryType expectedType) {
        if (categoryId == null) {
            return null;
        }
        return categories
                .findOwned(userId, categoryId)
                .filter(category -> category.type() == expectedType)
                .map(Category::id)
                .orElse(null);
    }

    private record ResetTarget(
            TransactionType type,
            UUID toAccountId,
            Currency toAccountCurrency,
            UUID categoryId,
            CategoryType categoryType) {}

    /**
     * Publishes an in-transaction event signaling that monthly reporting projections for the affected
     * calendar months must be rebuilt before commit.
     */
    private void publishReportRebuild(UUID userId, LocalDate... dates) {
        if (userId == null || dates == null || dates.length == 0) {
            return;
        }
        Set<YearMonth> affectedMonths = new TreeSet<>();
        for (LocalDate date : dates) {
            if (date != null) {
                affectedMonths.add(YearMonth.from(date));
            }
        }
        if (!affectedMonths.isEmpty()) {
            applicationEvents.publishEvent(
                    new TransactionReportRebuildEvent(userId, Set.copyOf(affectedMonths)));
        }
    }
}
