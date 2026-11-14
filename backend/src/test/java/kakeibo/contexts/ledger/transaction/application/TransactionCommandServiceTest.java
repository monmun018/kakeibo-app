package kakeibo.contexts.ledger.transaction.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountBalanceUpdater;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.Transaction;
import kakeibo.contexts.ledger.transaction.domain.Transaction.EntryReviewDecision;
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
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;

class TransactionCommandServiceTest {
    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-7000-8000-000000000003");
    private static final UUID TRANSACTION_ID =
            UUID.fromString("00000000-0000-7000-8000-000000000004");
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-08-12T00:00:00Z");
    private static final short MUFG_PROVIDER_CODE = 101;
    private static final short STRICT_SOURCE_MODE = 1;
    private static final short FLEXIBLE_SOURCE_MODE = 2;

    @Test
    void recordEntryPersistsTheAggregateAndAppliesItsBalanceImpact() {
        Dependencies dependencies = dependencies();
        when(dependencies.commandLog.normalizeCommandKey(" record-1 ")).thenReturn("record-1");
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        TransactionCommandResult result = new TransactionCommandResult(TRANSACTION_ID, "record-1", NOW);
        when(dependencies.commandLog.record(
                        USER_ID, "RECORD_TRANSACTION", "record-1", TRANSACTION_ID, NOW))
                .thenReturn(result);

        TransactionCommandResult actual =
                dependencies.service.recordEntry(
                        new RecordEntryCommand(
                                USER_ID,
                                " record-1 ",
                                ACCOUNT_ID,
                                CATEGORY_ID,
                                TransactionType.EXPENSE,
                                new BigDecimal("1200"),
                                Currency.JPY,
                                LocalDate.of(2026, 8, 12),
                                " lunch "));

        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(saved.capture());
        assertThat(saved.getValue().id()).isEqualTo(TRANSACTION_ID);
        assertThat(saved.getValue().note()).isEqualTo("lunch");
        verify(dependencies.balances).apply(saved.getValue().balanceImpact(), NOW);
        assertThat(actual).isEqualTo(result);
    }

    @Test
    void recordEntryLocksTheAccountBeforeReadingAndApplyingItsBalanceImpact() {
        Dependencies dependencies = dependencies();
        when(dependencies.commandLog.normalizeCommandKey("record-lock-1")).thenReturn("record-lock-1");
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(dependencies.commandLog.record(
                        eq(USER_ID), eq("RECORD_TRANSACTION"), eq("record-lock-1"), any(), eq(NOW)))
                .thenReturn(new TransactionCommandResult(TRANSACTION_ID, "record-lock-1", NOW));

        dependencies.service.recordEntry(
                new RecordEntryCommand(
                        USER_ID,
                        "record-lock-1",
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        TransactionType.EXPENSE,
                        new BigDecimal("1200"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "lunch"));

        InOrder accountOrder = inOrder(dependencies.accounts);
        accountOrder.verify(dependencies.accounts).lockAccountsForUpdate(USER_ID, List.of(ACCOUNT_ID));
        accountOrder.verify(dependencies.accounts).requireOwned(USER_ID, ACCOUNT_ID);
    }

    @Test
    void recordEntryRechecksIdempotencyAfterLockingTheAccount() {
        Dependencies dependencies = dependencies();
        TransactionCommandResult replay = new TransactionCommandResult(TRANSACTION_ID, "record-2", NOW);
        when(dependencies.commandLog.normalizeCommandKey("record-2")).thenReturn("record-2");
        when(dependencies.commandLog.existingResult(USER_ID, "record-2")).thenReturn(null, replay);

        TransactionCommandResult actual =
                dependencies.service.recordEntry(
                        new RecordEntryCommand(
                                USER_ID,
                                "record-2",
                                ACCOUNT_ID,
                                CATEGORY_ID,
                                TransactionType.EXPENSE,
                                new BigDecimal("1200"),
                                Currency.JPY,
                                LocalDate.of(2026, 8, 12),
                                "lunch"));

        assertThat(actual).isEqualTo(replay);
        verify(dependencies.commandLog, times(2)).existingResult(USER_ID, "record-2");
        verify(dependencies.transactions, never()).save(any(Transaction.class));
        verify(dependencies.balances, never()).apply(any(), any());
    }

    @Test
    void updateEntryResolvesCategoryTypeAndBothAccountCurrenciesBeforeUpdating() {
        Dependencies dependencies = dependencies();
        Transaction current =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 11),
                        null,
                        "old",
                        PostingStatus.POSTED,
                        true,
                        NOW.minusDays(1));
        UUID nextAccountId = UUID.fromString("00000000-0000-7000-8000-000000000005");
        when(dependencies.commandLog.normalizeCommandKey("update-1")).thenReturn("update-1");
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(current));
        when(dependencies.accounts.requireOwned(USER_ID, nextAccountId))
                .thenReturn(account(nextAccountId, Currency.USD));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.updateEntry(
                new UpdateEntryCommand(
                        USER_ID,
                        "update-1",
                        TRANSACTION_ID,
                        nextAccountId,
                        null,
                        null,
                        TransactionType.EXPENSE,
                        new BigDecimal("10"),
                        Currency.USD,
                        null,
                        null));

        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(saved.capture());
        assertThat(saved.getValue().accountId()).isEqualTo(nextAccountId);
        assertThat(saved.getValue().money()).isEqualTo(new Money(new BigDecimal("10"), Currency.USD));
        verify(dependencies.balances).apply(current.balanceImpact().reverse(), NOW);
        verify(dependencies.balances).apply(saved.getValue().balanceImpact(), NOW);
    }

    @Test
    void importedReplayReturnsThePersistedTransactionWithoutRepeatingSideEffects() {
        Dependencies dependencies = dependencies();
        Transaction existing =
                Transaction.reconstitute(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        Currency.JPY,
                        null,
                        null,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        LocalDate.of(2026, 8, 12),
                        "Mercari",
                        null,
                        PostingStatus.POSTED,
                        false,
                        "mail:1",
                        NOW,
                        NOW,
                        null);
        when(dependencies.transactions.findByIdempotencyKey(USER_ID, "mail:1"))
                .thenReturn(Optional.of(existing));

        UUID actual = dependencies.service.recordImportedTransaction(importedCommand("mail:1"));

        assertThat(actual).isEqualTo(TRANSACTION_ID);
        Mockito.verifyNoInteractions(dependencies.sources, dependencies.balances);
    }

    @Test
    void importedRecordingRechecksIdempotencyAfterLockingTheAccount() {
        Dependencies dependencies = dependencies();
        Transaction existing =
                Transaction.reconstitute(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        Currency.JPY,
                        null,
                        null,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        LocalDate.of(2026, 8, 12),
                        "Mercari",
                        null,
                        PostingStatus.POSTED,
                        false,
                        "mail:replay",
                        NOW,
                        NOW,
                        null);
        when(dependencies.transactions.findByIdempotencyKey(USER_ID, "mail:replay"))
                .thenReturn(Optional.empty(), Optional.of(existing));
        when(dependencies.writeFacts.lockOwned(USER_ID, ACCOUNT_ID, CATEGORY_ID))
                .thenReturn(
                        new TransactionWriteFacts(ACCOUNT_ID, Currency.JPY, CATEGORY_ID, CategoryType.EXPENSE));

        UUID actual = dependencies.service.recordImportedTransaction(importedCommand("mail:replay"));

        assertThat(actual).isEqualTo(TRANSACTION_ID);
        verify(dependencies.transactions, never()).save(any(Transaction.class));
        verify(dependencies.balances, never()).apply(any(), any());
    }

    @Test
    void importedTransactionPersistsSourceSeparatelyAndAppliesTheAggregateImpact() {
        Dependencies dependencies = dependencies();
        when(dependencies.writeFacts.lockOwned(USER_ID, ACCOUNT_ID, CATEGORY_ID))
                .thenReturn(
                        new TransactionWriteFacts(ACCOUNT_ID, Currency.JPY, CATEGORY_ID, CategoryType.EXPENSE));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        RecordImportedTransactionCommand command = importedCommand("mail:2");

        UUID actual = dependencies.service.recordImportedTransaction(command);

        assertThat(actual).isEqualTo(TRANSACTION_ID);
        verify(dependencies.sources).upsert(TRANSACTION_ID, command.source());
        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(saved.capture());
        verify(dependencies.balances).apply(saved.getValue().balanceImpact(), NOW);
    }

    @Test
    void categorizedImportDerivesDirectionCurrencyAndPostedStateFromLockedLedgerFacts() {
        Dependencies dependencies = dependencies();
        when(dependencies.writeFacts.lockOwned(USER_ID, ACCOUNT_ID, null))
                .thenReturn(new TransactionWriteFacts(ACCOUNT_ID, Currency.JPY, null, null));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        var source =
                new RecordCategorizedImportedTransactionCommand.SourceDetails(
                        "receipt",
                        "receipt_ocr",
                        null,
                        "receipt-1",
                        null,
                        null,
                        null,
                        "draft-1",
                        "receipt-1:draft-1",
                        null,
                        NOW,
                        NOW);

        UUID actual =
                dependencies.service.recordCategorizedImportedTransaction(
                        new RecordCategorizedImportedTransactionCommand(
                                USER_ID,
                                ACCOUNT_ID,
                                null,
                                new BigDecimal("1200"),
                                LocalDate.of(2026, 8, 9),
                                "Mercari",
                                "Mercari",
                                false,
                                null,
                                NOW,
                                source));

        assertThat(actual).isEqualTo(TRANSACTION_ID);
        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(saved.capture());
        Transaction transaction = saved.getValue();
        assertThat(transaction.userId()).isEqualTo(USER_ID);
        assertThat(transaction.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(transaction.categoryId()).isNull();
        assertThat(transaction.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(transaction.money().amount()).isEqualByComparingTo("1200");
        assertThat(transaction.money().currency()).isEqualTo(Currency.JPY);
        assertThat(transaction.transactionDate()).isEqualTo(LocalDate.of(2026, 8, 9));
        assertThat(transaction.counterpartyName()).isEqualTo("Mercari");
        assertThat(transaction.note()).isEqualTo("Mercari");
        assertThat(transaction.postingStatus()).isEqualTo(PostingStatus.POSTED);
        assertThat(transaction.userEdited()).isFalse();
        assertThat(transaction.idempotencyKey()).isNull();
        assertThat(transaction.createdAt()).isEqualTo(NOW);
        ArgumentCaptor<TransactionSource> savedSource =
                ArgumentCaptor.forClass(TransactionSource.class);
        verify(dependencies.sources)
                .upsert(ArgumentMatchers.eq(TRANSACTION_ID), savedSource.capture());
        assertThat(savedSource.getValue())
                .isEqualTo(
                        new TransactionSource(
                                "receipt",
                                "receipt_ocr",
                                null,
                                "receipt-1",
                                null,
                                null,
                                null,
                                "draft-1",
                                "receipt-1:draft-1",
                                null,
                                NOW,
                                NOW));
    }

    @Test
    void categoryValidationPreservesTheLedgerOwnershipFailureContract() {
        Dependencies dependencies = dependencies();
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(
                        () ->
                                dependencies.service.validateCategory(
                                        new ValidateTransactionCategoryCommand(USER_ID, CATEGORY_ID)))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Category not found");
    }

    @Test
    void importedValidationResolvesOwnershipAndDelegatesToTransactionDomainRules() {
        Dependencies dependencies = dependencies();
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.INCOME)));

        assertThatThrownBy(
                        () ->
                                dependencies.service.validate(
                                        new ValidateImportedTransactionCommand(
                                                USER_ID,
                                                ACCOUNT_ID,
                                                CATEGORY_ID,
                                                TransactionType.EXPENSE,
                                                new Money(new BigDecimal("1200"), Currency.JPY),
                                                LocalDate.of(2026, 8, 12),
                                                PostingStatus.POSTED)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Category type mismatch");

        Mockito.verifyNoInteractions(
                dependencies.transactions, dependencies.sources, dependencies.balances);
    }

    @Test
    void importedValidationRejectsNonPositiveAmountThroughTheRecordingDomainRule() {
        Dependencies dependencies = dependencies();
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));

        assertThatThrownBy(
                        () ->
                                dependencies.service.validate(
                                        new ValidateImportedTransactionCommand(
                                                USER_ID,
                                                ACCOUNT_ID,
                                                CATEGORY_ID,
                                                TransactionType.EXPENSE,
                                                new Money(BigDecimal.ZERO, Currency.JPY),
                                                LocalDate.of(2026, 8, 12),
                                                PostingStatus.POSTED)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("amount must be greater than zero");

        Mockito.verifyNoInteractions(
                dependencies.transactions, dependencies.sources, dependencies.balances);
    }

    @Test
    void importedTargetResolutionKeepsOwnershipAndCompatibilityRulesInLedger() {
        Dependencies dependencies = dependencies();
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));

        var target = dependencies.service.resolve(USER_ID, ACCOUNT_ID, CATEGORY_ID);

        assertThat(target.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(target.categoryId()).isEqualTo(CATEGORY_ID);
        assertThat(target.review(TransactionType.EXPENSE, "JPY"))
                .isEqualTo(EntryReviewDecision.ACCEPTED);
        assertThat(target.review(TransactionType.EXPENSE, "USD"))
                .isEqualTo(EntryReviewDecision.CURRENCY_MISMATCH);
        assertThat(target.review(TransactionType.INCOME, "JPY"))
                .isEqualTo(EntryReviewDecision.CATEGORY_MISMATCH);
    }

    @Test
    void importedRecordingReloadsFactsRatherThanTrustingAnEarlierReviewSnapshot() {
        Dependencies dependencies = dependencies();
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.writeFacts.lockOwned(USER_ID, ACCOUNT_ID, CATEGORY_ID))
                .thenReturn(
                        new TransactionWriteFacts(ACCOUNT_ID, Currency.USD, CATEGORY_ID, CategoryType.EXPENSE));

        var reviewed = dependencies.service.resolve(USER_ID, ACCOUNT_ID, CATEGORY_ID);
        assertThat(reviewed.review(TransactionType.EXPENSE, "JPY"))
                .isEqualTo(EntryReviewDecision.ACCEPTED);

        assertThatThrownBy(
                        () -> dependencies.service.recordImportedTransaction(importedCommand("statement:1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account currency must match transaction currency");
        verify(dependencies.accounts).requireOwned(USER_ID, ACCOUNT_ID);
        verify(dependencies.categories).findOwned(USER_ID, CATEGORY_ID);
        verify(dependencies.writeFacts).lockOwned(USER_ID, ACCOUNT_ID, CATEGORY_ID);
        verify(dependencies.transactions, times(2)).findByIdempotencyKey(USER_ID, "statement:1");
        verify(dependencies.transactions, never()).save(any(Transaction.class));
        Mockito.verifyNoInteractions(dependencies.sources, dependencies.balances);
    }

    @Test
    void recordTransferAppliesBothAccountDeltasAsOneBalanceImpact() {
        Dependencies dependencies = dependencies();
        UUID toAccountId = UUID.fromString("00000000-0000-7000-8000-000000000006");
        when(dependencies.commandLog.normalizeCommandKey("transfer-1")).thenReturn("transfer-1");
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.accounts.requireOwned(USER_ID, toAccountId))
                .thenReturn(account(toAccountId, Currency.JPY));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.recordTransfer(
                new RecordTransferCommand(
                        USER_ID,
                        "transfer-1",
                        ACCOUNT_ID,
                        toAccountId,
                        new BigDecimal("500"),
                        LocalDate.of(2026, 8, 12),
                        null));

        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(saved.capture());
        assertThat(saved.getValue().balanceImpact().accountDelta()).isEqualByComparingTo("-500");
        assertThat(saved.getValue().balanceImpact().counterDelta()).isEqualByComparingTo("500");
        verify(dependencies.balances).apply(saved.getValue().balanceImpact(), NOW);
        verify(dependencies.accounts)
                .lockAccountsForUpdate(
                        USER_ID, List.of(ACCOUNT_ID, toAccountId).stream().sorted().toList());
    }

    @Test
    void deleteEntryReversesBalanceAndAppendsDeletionAndBudgetImpactEvents() {
        Dependencies dependencies = dependencies();
        Transaction active =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        null,
                        null,
                        PostingStatus.POSTED,
                        true,
                        NOW.minusDays(1));
        when(dependencies.commandLog.normalizeCommandKey("delete-1")).thenReturn("delete-1");
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(active));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.deleteEntry(new DeleteEntryCommand(USER_ID, "delete-1", TRANSACTION_ID));

        verify(dependencies.balances).apply(active.balanceImpact().reverse(), NOW);
        verify(dependencies.events)
                .append(new TransactionDeletedV1(TRANSACTION_ID, TRANSACTION_ID, USER_ID, NOW));
        verify(dependencies.events)
                .append(
                        new TransactionBudgetImpactChangedV1(
                                TRANSACTION_ID,
                                TRANSACTION_ID,
                                USER_ID,
                                List.of(
                                        new TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1(
                                                CATEGORY_ID, "2026-08")),
                                NOW));
    }

    @Test
    void recordEntryForExpenseAppendsBudgetImpactChangedEvent() {
        Dependencies dependencies = dependencies();
        when(dependencies.commandLog.normalizeCommandKey("record-1")).thenReturn("record-1");
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.recordEntry(
                new RecordEntryCommand(
                        USER_ID,
                        "record-1",
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        TransactionType.EXPENSE,
                        new BigDecimal("1200"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "lunch"));

        verify(dependencies.events)
                .append(
                        new TransactionBudgetImpactChangedV1(
                                TRANSACTION_ID,
                                TRANSACTION_ID,
                                USER_ID,
                                List.of(
                                        new TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1(
                                                CATEGORY_ID, "2026-08")),
                                NOW));
    }

    @Test
    void recordEntryForIncomeDoesNotAppendBudgetImpactChangedEvent() {
        Dependencies dependencies = dependencies();
        when(dependencies.commandLog.normalizeCommandKey("record-inc")).thenReturn("record-inc");
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.INCOME)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.recordEntry(
                new RecordEntryCommand(
                        USER_ID,
                        "record-inc",
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        TransactionType.INCOME,
                        new BigDecimal("50000"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "salary"));

        verify(dependencies.events, never()).append(any(TransactionBudgetImpactChangedV1.class));
    }

    @Test
    void updateEntryAppendsSortedUniqueUnionOfAffectedPeriods() {
        Dependencies dependencies = dependencies();
        UUID categoryTwo = UUID.fromString("00000000-0000-7000-8000-000000000009");
        Transaction current =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 11),
                        null,
                        "old",
                        PostingStatus.POSTED,
                        true,
                        NOW.minusDays(1));
        when(dependencies.commandLog.normalizeCommandKey("update-1")).thenReturn("update-1");
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(current));
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, categoryTwo))
                .thenReturn(Optional.of(category(categoryTwo, CategoryType.EXPENSE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.updateEntry(
                new UpdateEntryCommand(
                        USER_ID,
                        "update-1",
                        TRANSACTION_ID,
                        ACCOUNT_ID,
                        null,
                        categoryTwo,
                        TransactionType.EXPENSE,
                        new BigDecimal("1500"),
                        Currency.JPY,
                        LocalDate.of(2026, 9, 1),
                        "new"));

        // CATEGORY_ID and categoryTwo should be sorted deterministically by categoryId then month
        List<TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1> expectedPeriods =
                CATEGORY_ID.compareTo(categoryTwo) < 0
                        ? List.of(
                                new TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1(CATEGORY_ID, "2026-08"),
                                new TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1(categoryTwo, "2026-09"))
                        : List.of(
                                new TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1(categoryTwo, "2026-09"),
                                new TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1(
                                        CATEGORY_ID, "2026-08"));

        verify(dependencies.events)
                .append(
                        new TransactionBudgetImpactChangedV1(
                                TRANSACTION_ID, TRANSACTION_ID, USER_ID, expectedPeriods, NOW));
    }

    @Test
    void updateEntryExpenseToIncomeAppendsOldPeriodOnly() {
        Dependencies dependencies = dependencies();
        Transaction current =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 11),
                        null,
                        "old",
                        PostingStatus.POSTED,
                        true,
                        NOW.minusDays(1));
        when(dependencies.commandLog.normalizeCommandKey("update-inc")).thenReturn("update-inc");
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(current));
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.INCOME)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.updateEntry(
                new UpdateEntryCommand(
                        USER_ID,
                        "update-inc",
                        TRANSACTION_ID,
                        ACCOUNT_ID,
                        null,
                        CATEGORY_ID,
                        TransactionType.INCOME,
                        new BigDecimal("1500"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 15),
                        "new-inc"));

        verify(dependencies.events)
                .append(
                        new TransactionBudgetImpactChangedV1(
                                TRANSACTION_ID,
                                TRANSACTION_ID,
                                USER_ID,
                                List.of(
                                        new TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1(
                                                CATEGORY_ID, "2026-08")),
                                NOW));
    }

    @Test
    void updateEntryIncomeToIncomeDoesNotAppendBudgetImpactEvent() {
        Dependencies dependencies = dependencies();
        Transaction current =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.INCOME,
                        TransactionType.INCOME,
                        new Money(new BigDecimal("50000"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 11),
                        null,
                        "salary",
                        PostingStatus.POSTED,
                        true,
                        NOW.minusDays(1));
        when(dependencies.commandLog.normalizeCommandKey("update-inc2")).thenReturn("update-inc2");
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(current));
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.INCOME)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.updateEntry(
                new UpdateEntryCommand(
                        USER_ID,
                        "update-inc2",
                        TRANSACTION_ID,
                        ACCOUNT_ID,
                        null,
                        CATEGORY_ID,
                        TransactionType.INCOME,
                        new BigDecimal("60000"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 15),
                        "bonus"));

        verify(dependencies.events, never()).append(any(TransactionBudgetImpactChangedV1.class));
    }

    @Test
    void deleteEntryForIncomeAppendsOnlyDeletionEventNotBudgetImpact() {
        Dependencies dependencies = dependencies();
        Transaction active =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.INCOME,
                        TransactionType.INCOME,
                        new Money(new BigDecimal("50000"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        null,
                        null,
                        PostingStatus.POSTED,
                        true,
                        NOW.minusDays(1));
        when(dependencies.commandLog.normalizeCommandKey("delete-inc")).thenReturn("delete-inc");
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(active));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.deleteEntry(new DeleteEntryCommand(USER_ID, "delete-inc", TRANSACTION_ID));

        verify(dependencies.balances).apply(active.balanceImpact().reverse(), NOW);
        verify(dependencies.events)
                .append(new TransactionDeletedV1(TRANSACTION_ID, TRANSACTION_ID, USER_ID, NOW));
        verify(dependencies.events, never()).append(any(TransactionBudgetImpactChangedV1.class));
    }

    @Test
    void importedExpenseTransactionAppendsBudgetImpactEvent() {
        Dependencies dependencies = dependencies();
        when(dependencies.writeFacts.lockOwned(USER_ID, ACCOUNT_ID, CATEGORY_ID))
                .thenReturn(
                        new TransactionWriteFacts(ACCOUNT_ID, Currency.JPY, CATEGORY_ID, CategoryType.EXPENSE));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        RecordImportedTransactionCommand command = importedCommand("mail:imp-exp");

        dependencies.service.recordImportedTransaction(command);

        verify(dependencies.events)
                .append(
                        new TransactionBudgetImpactChangedV1(
                                TRANSACTION_ID,
                                TRANSACTION_ID,
                                USER_ID,
                                List.of(
                                        new TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1(
                                                CATEGORY_ID, "2026-08")),
                                NOW));
    }

    @Test
    void uncategorizedImportedTransactionDoesNotAppendBudgetImpactEvent() {
        Dependencies dependencies = dependencies();
        when(dependencies.writeFacts.lockOwned(USER_ID, ACCOUNT_ID, null))
                .thenReturn(new TransactionWriteFacts(ACCOUNT_ID, Currency.JPY, null, null));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.recordCategorizedImportedTransaction(
                new RecordCategorizedImportedTransactionCommand(
                        USER_ID,
                        ACCOUNT_ID,
                        null,
                        new BigDecimal("1200"),
                        LocalDate.of(2026, 8, 9),
                        "Store",
                        "Store",
                        false,
                        null,
                        NOW,
                        null));

        verify(dependencies.events, never()).append(any(TransactionBudgetImpactChangedV1.class));
    }

    private static RecordImportedTransactionCommand importedCommand(String idempotencyKey) {
        return new RecordImportedTransactionCommand(
                USER_ID,
                ACCOUNT_ID,
                CATEGORY_ID,
                TransactionType.EXPENSE,
                new Money(new BigDecimal("1200"), Currency.JPY),
                LocalDate.of(2026, 8, 12),
                "Mercari",
                null,
                PostingStatus.POSTED,
                false,
                idempotencyKey,
                NOW,
                new TransactionSource(
                        "mail",
                        "mercari",
                        "account",
                        "provider-1",
                        null,
                        null,
                        null,
                        null,
                        "mail:1",
                        "{}",
                        NOW,
                        NOW));
    }

    private static WalletAccount account(UUID id, Currency currency) {
        return new WalletAccount(
                id,
                USER_ID,
                "Wallet",
                AccountType.CASH,
                currency,
                null,
                null,
                BigDecimal.ZERO,
                null,
                BigDecimal.ZERO,
                NOW,
                NOW);
    }

    @Test
    void updateEntryThrowsWhenModifyingStrictBankImportFieldsWithoutConfirmUnlock() {
        Dependencies dependencies = dependencies();
        Transaction existing =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1000"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "Bank ATM",
                        "Initial note",
                        PostingStatus.POSTED,
                        false,
                        NOW);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.sources.find(TRANSACTION_ID))
                .thenReturn(
                        Optional.of(
                                new TransactionSource(
                                        MUFG_PROVIDER_CODE, "doc-1", STRICT_SOURCE_MODE)));

        UpdateEntryCommand command =
                new UpdateEntryCommand(
                        USER_ID,
                        "cmd-key",
                        TRANSACTION_ID,
                        ACCOUNT_ID,
                        null,
                        CATEGORY_ID,
                        TransactionType.EXPENSE,
                        new BigDecimal("2000"), // changed amount
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "Updated note",
                        false); // unlock not confirmed

        assertThatThrownBy(() -> dependencies.service.updateEntry(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("SOURCE_FIELD_LOCKED");
    }

    @Test
    void updateEntryDowngradesToFlexibleWhenModifyingStrictBankImportFieldsWithConfirmUnlock() {
        Dependencies dependencies = dependencies();
        Transaction existing =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1000"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "Bank ATM",
                        "Initial note",
                        PostingStatus.POSTED,
                        false,
                        NOW);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.sources.find(TRANSACTION_ID))
                .thenReturn(
                        Optional.of(
                                new TransactionSource(
                                        MUFG_PROVIDER_CODE, "doc-1", STRICT_SOURCE_MODE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(dependencies.commandLog.record(any(), any(), any(), any(), any()))
                .thenReturn(new TransactionCommandResult(TRANSACTION_ID, "cmd-key", NOW));

        UpdateEntryCommand command =
                new UpdateEntryCommand(
                        USER_ID,
                        "cmd-key",
                        TRANSACTION_ID,
                        ACCOUNT_ID,
                        null,
                        CATEGORY_ID,
                        TransactionType.EXPENSE,
                        new BigDecimal("2000"), // changed amount
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "Updated note",
                        true); // unlock confirmed!

        TransactionCommandResult result = dependencies.service.updateEntry(command);
        assertThat(result.transactionId()).isEqualTo(TRANSACTION_ID);

        ArgumentCaptor<TransactionSource> sourceCaptor =
                ArgumentCaptor.forClass(TransactionSource.class);
        verify(dependencies.sources).upsert(eq(TRANSACTION_ID), sourceCaptor.capture());
        assertThat(sourceCaptor.getValue().sourceMode()).isEqualTo(FLEXIBLE_SOURCE_MODE);
    }

    @Test
    void updateEntryPreservesSourceAccountProvenanceWhenUnlocking() {
        Dependencies dependencies = dependencies();
        UUID movedAccountId = UUID.fromString("00000000-0000-7000-8000-000000000005");
        UUID sourceAccountId = UUID.fromString("00000000-0000-7000-8000-000000000006");
        Transaction existing =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1000"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "Bank ATM",
                        "Initial note",
                        PostingStatus.POSTED,
                        false,
                        NOW);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, movedAccountId))
                .thenReturn(account(movedAccountId, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.sources.find(TRANSACTION_ID))
                .thenReturn(
                        Optional.of(
                                new TransactionSource(
                                        MUFG_PROVIDER_CODE,
                                        sourceAccountId,
                                        "doc-1",
                                        STRICT_SOURCE_MODE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(dependencies.commandLog.record(any(), any(), any(), any(), any()))
                .thenReturn(new TransactionCommandResult(TRANSACTION_ID, "cmd-key", NOW));

        dependencies.service.updateEntry(
                new UpdateEntryCommand(
                        USER_ID,
                        "cmd-key",
                        TRANSACTION_ID,
                        movedAccountId,
                        null,
                        CATEGORY_ID,
                        TransactionType.EXPENSE,
                        new BigDecimal("2000"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "Updated note",
                        true));

        ArgumentCaptor<TransactionSource> sourceCaptor =
                ArgumentCaptor.forClass(TransactionSource.class);
        verify(dependencies.sources).upsert(eq(TRANSACTION_ID), sourceCaptor.capture());
        assertThat(sourceCaptor.getValue().providerAccountRef()).isEqualTo(sourceAccountId.toString());
        assertThat(sourceCaptor.getValue().sourceDocumentRef()).isEqualTo("doc-1");
        assertThat(sourceCaptor.getValue().sourceMode()).isEqualTo(FLEXIBLE_SOURCE_MODE);
    }

    @Test
    void resetTransactionFromSourceRestoresOriginalValuesPreservesNoteAndSetsStrict() {
        Dependencies dependencies = dependencies();
        Transaction existing =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("2000"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 15),
                        "Custom Counterparty",
                        "User custom note",
                        PostingStatus.POSTED,
                        true,
                        NOW);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.sources.find(TRANSACTION_ID))
                .thenReturn(
                        Optional.of(
                                new TransactionSource(
                                        MUFG_PROVIDER_CODE, "doc-1", FLEXIBLE_SOURCE_MODE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UUID actual =
                dependencies.service.resetTransactionFromSource(
                        USER_ID,
                        TRANSACTION_ID,
                        LocalDate.of(2026, 8, 12),
                        new BigDecimal("1000"),
                        TransactionType.EXPENSE,
                        "Bank Counterparty",
                        "Bank Summary / Details");

        assertThat(actual).isEqualTo(TRANSACTION_ID);
        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(txCaptor.capture());
        Transaction savedTx = txCaptor.getValue();
        assertThat(savedTx.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(savedTx.money().amount()).isEqualByComparingTo("1000");
        assertThat(savedTx.transactionDate()).isEqualTo(LocalDate.of(2026, 8, 12));
        assertThat(savedTx.counterpartyName()).isEqualTo("Bank Counterparty");
        assertThat(savedTx.note()).isEqualTo("User custom note");
        assertThat(savedTx.categoryId()).isEqualTo(CATEGORY_ID);

        ArgumentCaptor<TransactionSource> sourceCaptor =
                ArgumentCaptor.forClass(TransactionSource.class);
        verify(dependencies.sources).upsert(eq(TRANSACTION_ID), sourceCaptor.capture());
        assertThat(sourceCaptor.getValue().sourceMode()).isEqualTo(STRICT_SOURCE_MODE);
    }

    @Test
    void resetTransactionFromSourceRestoresThePersistedSourceAccount() {
        Dependencies dependencies = dependencies();
        UUID sourceAccountId = UUID.fromString("00000000-0000-7000-8000-000000000005");
        Transaction existing =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("2000"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 15),
                        "Custom Counterparty",
                        "User custom note",
                        PostingStatus.POSTED,
                        true,
                        NOW);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, sourceAccountId))
                .thenReturn(account(sourceAccountId, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.sources.find(TRANSACTION_ID))
                .thenReturn(
                        Optional.of(
                                new TransactionSource(
                                        MUFG_PROVIDER_CODE, "doc-1", FLEXIBLE_SOURCE_MODE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.resetTransactionFromSource(
                USER_ID,
                TRANSACTION_ID,
                sourceAccountId,
                LocalDate.of(2026, 8, 12),
                new BigDecimal("1000"),
                TransactionType.EXPENSE,
                "Bank Counterparty",
                "Bank Summary / Details");

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(txCaptor.capture());
        assertThat(txCaptor.getValue().accountId()).isEqualTo(sourceAccountId);
        assertThat(txCaptor.getValue().money().currency()).isEqualTo(Currency.JPY);
    }

    @Test
    void resetTransactionFromSourceRestoresIncomeDirectionAndClearsIncompatibleExpenseCategory() {
        Dependencies dependencies = dependencies();
        Transaction existing =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("5000"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 20),
                        "Custom Counterparty",
                        "User note",
                        PostingStatus.POSTED,
                        true,
                        NOW);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.sources.find(TRANSACTION_ID))
                .thenReturn(
                        Optional.of(
                                new TransactionSource(
                                        MUFG_PROVIDER_CODE, "doc-2", FLEXIBLE_SOURCE_MODE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UUID actual =
                dependencies.service.resetTransactionFromSource(
                        USER_ID,
                        TRANSACTION_ID,
                        LocalDate.of(2026, 8, 10),
                        new BigDecimal("250000"),
                        TransactionType.INCOME,
                        "Employer Inc",
                        "Salary Deposit");

        assertThat(actual).isEqualTo(TRANSACTION_ID);
        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(txCaptor.capture());
        Transaction savedTx = txCaptor.getValue();
        assertThat(savedTx.type()).isEqualTo(TransactionType.INCOME);
        assertThat(savedTx.money().amount()).isEqualByComparingTo("250000");
        assertThat(savedTx.counterpartyName()).isEqualTo("Employer Inc");
        assertThat(savedTx.note()).isEqualTo("User note");
        assertThat(savedTx.categoryId()).isNull();
    }

    @Test
    void resetTransactionFromSourcePreservesTransferAndResolvesTargetAccountCurrency() {
        Dependencies dependencies = dependencies();
        UUID toAccountId = UUID.fromString("00000000-0000-7000-8000-000000000006");
        Transaction existing =
                Transaction.recordTransfer(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        Currency.JPY,
                        toAccountId,
                        Currency.JPY,
                        new Money(new BigDecimal("3000"), Currency.JPY),
                        LocalDate.of(2026, 8, 15),
                        "Transfer note",
                        PostingStatus.POSTED,
                        NOW);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.accounts.requireOwned(USER_ID, toAccountId))
                .thenReturn(account(toAccountId, Currency.JPY));
        when(dependencies.sources.find(TRANSACTION_ID))
                .thenReturn(
                        Optional.of(
                                new TransactionSource(
                                        MUFG_PROVIDER_CODE, "doc-3", FLEXIBLE_SOURCE_MODE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UUID actual =
                dependencies.service.resetTransactionFromSource(
                        USER_ID,
                        TRANSACTION_ID,
                        LocalDate.of(2026, 8, 12),
                        new BigDecimal("1500"),
                        TransactionType.EXPENSE,
                        "Suica Operator",
                        "MUFG Suica Charge");

        assertThat(actual).isEqualTo(TRANSACTION_ID);
        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(txCaptor.capture());
        Transaction savedTx = txCaptor.getValue();
        assertThat(savedTx.type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(savedTx.toAccountId()).isEqualTo(toAccountId);
        assertThat(savedTx.money().amount()).isEqualByComparingTo("1500");
        assertThat(savedTx.transactionDate()).isEqualTo(LocalDate.of(2026, 8, 12));
        assertThat(savedTx.counterpartyName()).isEqualTo("Suica Operator");
        assertThat(savedTx.note()).isEqualTo("Transfer note");
        assertThat(savedTx.categoryId()).isNull();

        ArgumentCaptor<TransactionSource> sourceCaptor =
                ArgumentCaptor.forClass(TransactionSource.class);
        verify(dependencies.sources).upsert(eq(TRANSACTION_ID), sourceCaptor.capture());
        assertThat(sourceCaptor.getValue().sourceMode()).isEqualTo(STRICT_SOURCE_MODE);
    }

    @Test
    void resetTransactionFromSourceDropsTransferWhenRestoredAccountIsItsTarget() {
        Dependencies dependencies = dependencies();
        UUID sourceAccountId = UUID.fromString("00000000-0000-7000-8000-000000000005");
        Transaction existing =
                Transaction.recordTransfer(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        Currency.JPY,
                        sourceAccountId,
                        Currency.JPY,
                        new Money(new BigDecimal("3000"), Currency.JPY),
                        LocalDate.of(2026, 8, 15),
                        "Transfer note",
                        PostingStatus.POSTED,
                        NOW);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, sourceAccountId))
                .thenReturn(account(sourceAccountId, Currency.JPY));
        when(dependencies.sources.find(TRANSACTION_ID))
                .thenReturn(
                        Optional.of(
                                new TransactionSource(
                                        MUFG_PROVIDER_CODE, "doc-4", FLEXIBLE_SOURCE_MODE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.resetTransactionFromSource(
                USER_ID,
                TRANSACTION_ID,
                sourceAccountId,
                LocalDate.of(2026, 8, 12),
                new BigDecimal("1500"),
                TransactionType.EXPENSE,
                "Merchant",
                "Original expense");

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(txCaptor.capture());
        assertThat(txCaptor.getValue().type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(txCaptor.getValue().accountId()).isEqualTo(sourceAccountId);
        assertThat(txCaptor.getValue().toAccountId()).isNull();
    }

    @Test
    void resetTransactionFromSourceDropsTransferWhenRestoredCurrencyDiffersFromTarget() {
        Dependencies dependencies = dependencies();
        UUID sourceAccountId = UUID.fromString("00000000-0000-7000-8000-000000000005");
        UUID targetAccountId = UUID.fromString("00000000-0000-7000-8000-000000000006");
        Transaction existing =
                Transaction.recordTransfer(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        Currency.USD,
                        targetAccountId,
                        Currency.USD,
                        new Money(new BigDecimal("30"), Currency.USD),
                        LocalDate.of(2026, 8, 15),
                        "Transfer note",
                        PostingStatus.POSTED,
                        NOW);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, sourceAccountId))
                .thenReturn(account(sourceAccountId, Currency.JPY));
        when(dependencies.accounts.requireOwned(USER_ID, targetAccountId))
                .thenReturn(account(targetAccountId, Currency.USD));
        when(dependencies.sources.find(TRANSACTION_ID))
                .thenReturn(
                        Optional.of(
                                new TransactionSource(
                                        MUFG_PROVIDER_CODE, "doc-5", FLEXIBLE_SOURCE_MODE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.resetTransactionFromSource(
                USER_ID,
                TRANSACTION_ID,
                sourceAccountId,
                LocalDate.of(2026, 8, 12),
                new BigDecimal("1500"),
                TransactionType.EXPENSE,
                "Merchant",
                "Original expense");

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(dependencies.transactions).save(txCaptor.capture());
        assertThat(txCaptor.getValue().type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(txCaptor.getValue().toAccountId()).isNull();
        assertThat(txCaptor.getValue().money().currency()).isEqualTo(Currency.JPY);
    }

    @Test
    void updateEntryMovingTransactionAcrossMonthsPublishesBothMonthsInReportRebuildEvent() {
        Dependencies dependencies = dependencies();
        Transaction existing =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 7, 25),
                        null,
                        "July expense",
                        PostingStatus.POSTED,
                        true,
                        NOW);
        when(dependencies.commandLog.normalizeCommandKey("update-month-move"))
                .thenReturn("update-month-move");
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.accounts.requireOwned(USER_ID, ACCOUNT_ID))
                .thenReturn(account(ACCOUNT_ID, Currency.JPY));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.updateEntry(
                new UpdateEntryCommand(
                        USER_ID,
                        "update-month-move",
                        TRANSACTION_ID,
                        ACCOUNT_ID,
                        null,
                        CATEGORY_ID,
                        TransactionType.EXPENSE,
                        new BigDecimal("1200"),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 5),
                        "Moved to August"));

        verify(dependencies.applicationEvents)
                .publishEvent(
                        new TransactionReportRebuildEvent(
                                USER_ID,
                                Set.of(
                                        YearMonth.of(2026, 7), YearMonth.of(2026, 8))));
    }

    @Test
    void deleteEntryPublishesTransactionMonthInReportRebuildEvent() {
        Dependencies dependencies = dependencies();
        Transaction existing =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        null,
                        "Lunch",
                        PostingStatus.POSTED,
                        true,
                        NOW);
        when(dependencies.commandLog.normalizeCommandKey("delete-1")).thenReturn("delete-1");
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        dependencies.service.deleteEntry(new DeleteEntryCommand(USER_ID, "delete-1", TRANSACTION_ID));

        verify(dependencies.applicationEvents)
                .publishEvent(
                        new TransactionReportRebuildEvent(
                                USER_ID, Set.of(YearMonth.of(2026, 8))));
    }

    @Test
    void recordTransferPersistsAttachedSourceProvenanceWithProviderFields() {
        Dependencies dependencies = dependencies();
        UUID toAccountId = UUID.fromString("00000000-0000-7000-8000-000000000099");
        when(dependencies.commandLog.normalizeCommandKey("mufg-transfer-doc-1"))
                .thenReturn("mufg-transfer-doc-1");
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(dependencies.commandLog.record(
                        USER_ID, "RECORD_TRANSFER", "mufg-transfer-doc-1", TRANSACTION_ID, NOW))
                .thenReturn(new TransactionCommandResult(TRANSACTION_ID, "mufg-transfer-doc-1", NOW));

        TransactionSource mufgSource =
                new TransactionSource(MUFG_PROVIDER_CODE, ACCOUNT_ID, "doc-1", FLEXIBLE_SOURCE_MODE);
        dependencies.service.recordTransfer(
                new RecordTransferCommand(
                        USER_ID,
                        "mufg-transfer-doc-1",
                        ACCOUNT_ID,
                        toAccountId,
                        new BigDecimal("2500"),
                        LocalDate.of(2026, 8, 12),
                        "Transfer to Suica",
                        mufgSource));

        ArgumentCaptor<TransactionSource> sourceCaptor =
                ArgumentCaptor.forClass(TransactionSource.class);
        verify(dependencies.sources).upsert(eq(TRANSACTION_ID), sourceCaptor.capture());
        TransactionSource persisted = sourceCaptor.getValue();
        assertThat(persisted.providerCode()).isEqualTo(MUFG_PROVIDER_CODE);
        assertThat(persisted.providerAccountRef()).isEqualTo(ACCOUNT_ID.toString());
        assertThat(persisted.sourceDocumentRef()).isEqualTo("doc-1");
        assertThat(persisted.sourceMode()).isEqualTo(FLEXIBLE_SOURCE_MODE);
    }

    @Test
    void recordImportedTransactionPreservesExtendedProviderFieldsInSourceProvenance() {
        Dependencies dependencies = dependencies();
        when(dependencies.writeFacts.lockOwned(USER_ID, ACCOUNT_ID, CATEGORY_ID))
                .thenReturn(
                        new TransactionWriteFacts(
                                ACCOUNT_ID, Currency.JPY, CATEGORY_ID, CategoryType.EXPENSE));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TransactionSource mufgSource =
                new TransactionSource(MUFG_PROVIDER_CODE, ACCOUNT_ID, "mufg-doc-1", STRICT_SOURCE_MODE);
        UUID recordedId =
                dependencies.service.recordImportedTransaction(
                        new RecordImportedTransactionCommand(
                                USER_ID,
                                ACCOUNT_ID,
                                CATEGORY_ID,
                                TransactionType.EXPENSE,
                                new Money(new BigDecimal("1200"), Currency.JPY),
                                LocalDate.of(2026, 8, 12),
                                "Merchant",
                                "Imported",
                                PostingStatus.POSTED,
                                false,
                                "mufg:mufg-doc-1",
                                NOW,
                                mufgSource));

        assertThat(recordedId).isEqualTo(TRANSACTION_ID);
        ArgumentCaptor<TransactionSource> sourceCaptor =
                ArgumentCaptor.forClass(TransactionSource.class);
        verify(dependencies.sources).upsert(eq(TRANSACTION_ID), sourceCaptor.capture());
        assertThat(sourceCaptor.getValue().providerCode()).isEqualTo(MUFG_PROVIDER_CODE);
        assertThat(sourceCaptor.getValue().sourceDocumentRef()).isEqualTo("mufg-doc-1");
        assertThat(sourceCaptor.getValue().sourceMode()).isEqualTo(STRICT_SOURCE_MODE);
    }

    @Test
    void resetImportedTransactionDelegatesSourceResetAndMarksSourceStrict() {
        Dependencies dependencies = dependencies();
        Transaction existing =
                Transaction.reconstitute(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        Currency.JPY,
                        null,
                        null,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1800"), Currency.JPY),
                        LocalDate.of(2026, 8, 13),
                        "Edited Counterparty",
                        "User edited note",
                        PostingStatus.POSTED,
                        true,
                        "mufg:mufg-doc-2",
                        NOW,
                        NOW,
                        null);
        TransactionSource flexibleSource =
                new TransactionSource(MUFG_PROVIDER_CODE, ACCOUNT_ID, "mufg-doc-2", FLEXIBLE_SOURCE_MODE);
        when(dependencies.transactions.findActive(USER_ID, TRANSACTION_ID))
                .thenReturn(Optional.of(existing));
        when(dependencies.categories.findOwned(USER_ID, CATEGORY_ID))
                .thenReturn(Optional.of(category(CATEGORY_ID, CategoryType.EXPENSE)));
        when(dependencies.transactions.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(dependencies.sources.find(TRANSACTION_ID)).thenReturn(Optional.of(flexibleSource));

        UUID resetId =
                dependencies.service.resetImportedTransaction(
                        new ResetImportedTransactionCommand(
                                USER_ID,
                                TRANSACTION_ID,
                                ACCOUNT_ID,
                                LocalDate.of(2026, 8, 12),
                                new BigDecimal("1200"),
                                TransactionType.EXPENSE,
                                "Original Counterparty",
                                "Original description"));

        assertThat(resetId).isEqualTo(TRANSACTION_ID);
        verify(dependencies.sources)
                .upsert(
                        eq(TRANSACTION_ID),
                        ArgumentMatchers.argThat(src -> src.sourceMode() == STRICT_SOURCE_MODE));
    }

    private static Category category(UUID id, CategoryType type) {
        return new Category(id, USER_ID, "Category", type, null, 0, null, null, NOW, NOW);
    }

    private static Dependencies dependencies() {
        return new Dependencies();
    }

    private static final class Dependencies {
        private final AccountRepository accounts = mock(AccountRepository.class);
        private final CategoryRepository categories = mock(CategoryRepository.class);
        private final TransactionRepository transactions = mock(TransactionRepository.class);
        private final TransactionSourceRepository sources = mock(TransactionSourceRepository.class);
        private final TransactionWriteFactRepository writeFacts =
                mock(TransactionWriteFactRepository.class);
        private final AccountBalanceUpdater balances = mock(AccountBalanceUpdater.class);
        private final TransactionCommandLog commandLog = mock(TransactionCommandLog.class);
        private TransactionEvents events = mock(TransactionEvents.class);
        private final ApplicationEventPublisher applicationEvents =
                mock(ApplicationEventPublisher.class);
        private final Clock clock = Clock.fixed(Instant.parse("2026-08-12T00:00:00Z"), ZoneOffset.UTC);
        private final UuidGenerator ids = mock(UuidGenerator.class);
        private TransactionCommandService service;

        private Dependencies() {
            when(ids.generate()).thenReturn(TRANSACTION_ID);
            when(accounts.requireOwned(eq(USER_ID), any()))
                    .thenAnswer(invocation -> account(invocation.getArgument(1), Currency.JPY));
            rebuildService();
        }

        private void rebuildService() {
            service =
                    new TransactionCommandService(
                            accounts,
                            categories,
                            writeFacts,
                            transactions,
                            sources,
                            balances,
                            commandLog,
                            events,
                            applicationEvents,
                            clock,
                            ids);
        }
    }
}
