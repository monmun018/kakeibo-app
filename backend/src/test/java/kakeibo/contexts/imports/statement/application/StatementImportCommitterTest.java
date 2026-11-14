package kakeibo.contexts.imports.statement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.CommitImportCommand;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportItemResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionDuplicateChecker;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver.ImportedTransactionTarget;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class StatementImportCommitterTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID PREVIEW_ID = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-7000-8000-000000000003");

    @Test
    void mapsAcceptedStatementRowToPdfLedgerSourceMetadata() {
        ImportedTransactionDuplicateChecker duplicates =
                mock(ImportedTransactionDuplicateChecker.class);
        TransactionCommands commands = mock(TransactionCommands.class);
        MonthlySnapshotCommandService reports = mock(MonthlySnapshotCommandService.class);
        when(duplicates.hasIdempotencyKey(USER_ID, "commit-key:import:row-1")).thenReturn(false);
        when(duplicates.existsDuplicate(
                        USER_ID,
                        ACCOUNT_ID,
                        LocalDate.of(2026, 8, 9),
                        new BigDecimal("1200"),
                        "Mercari purchase"))
                .thenReturn(false);
        StatementImportCommitter processor =
                new StatementImportCommitter(duplicates, commands, reports);
        ImportedTransactionTarget target =
                new ImportedTransactionTarget(ACCOUNT_ID, Currency.JPY, null, null);
        ImportPreviewResult preview = preview();

        processor.commit(
                new CommitImportCommand(
                        USER_ID, PREVIEW_ID, ACCOUNT_ID, null, "{description}", "ALLOW", null, "commit-key"),
                preview,
                target);

        ArgumentCaptor<RecordImportedTransactionCommand> commandCaptor =
                ArgumentCaptor.forClass(RecordImportedTransactionCommand.class);
        verify(commands).recordImportedTransaction(commandCaptor.capture());
        RecordImportedTransactionCommand command = commandCaptor.getValue();
        assertThat(command.userId()).isEqualTo(USER_ID);
        assertThat(command.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(command.categoryId()).isNull();
        assertThat(command.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(command.money().amount()).isEqualByComparingTo("1200");
        assertThat(command.money().currency()).isEqualTo(Currency.JPY);
        assertThat(command.transactionDate()).isEqualTo(LocalDate.of(2026, 8, 9));
        assertThat(command.counterpartyName()).isEqualTo("Mercari purchase");
        assertThat(command.note()).isEqualTo("Mercari purchase");
        assertThat(command.postingStatus()).isEqualTo(PostingStatus.POSTED);
        assertThat(command.userEdited()).isFalse();
        assertThat(command.idempotencyKey()).isEqualTo("commit-key:import:row-1");
        assertThat(command.source().sourceType()).isEqualTo("pdf");
        assertThat(command.source().provider()).isEqualTo("pdf_import");
        assertThat(command.source().providerAccountRef()).isNull();
        assertThat(command.source().providerTransactionId()).isNull();
        assertThat(command.source().providerPendingId()).isNull();
        assertThat(command.source().importSessionId()).isEqualTo(PREVIEW_ID);
        assertThat(command.source().sourceFileHash()).isNull();
        assertThat(command.source().sourceRowHash()).isEqualTo("row-1");
        assertThat(command.source().dedupeKey()).isEqualTo(PREVIEW_ID + ":row-1");
        assertThat(command.source().rawPayloadJson()).isEqualTo("2026/08/09 MERCARI -1200");
        assertThat(command.acceptedAt()).isNotNull();
        assertThat(command.source().firstSeenAt()).isEqualTo(command.acceptedAt());
        assertThat(command.source().lastSeenAt()).isEqualTo(command.acceptedAt());
    }

    @Test
    void skipStrategyKeepsDuplicateRowsOutOfLedgerAndReportsTheReason() {
        ImportedTransactionDuplicateChecker duplicates =
                mock(ImportedTransactionDuplicateChecker.class);
        TransactionCommands commands = mock(TransactionCommands.class);
        when(duplicates.existsDuplicate(
                        USER_ID,
                        ACCOUNT_ID,
                        LocalDate.of(2026, 8, 9),
                        new BigDecimal("1200"),
                        "Mercari purchase"))
                .thenReturn(true);
        StatementImportCommitter committer =
                new StatementImportCommitter(
                        duplicates, commands, mock(MonthlySnapshotCommandService.class));

        var result =
                committer.commit(
                        new CommitImportCommand(
                                USER_ID, PREVIEW_ID, ACCOUNT_ID, null, null, "SKIP", null, null),
                        preview(),
                        new ImportedTransactionTarget(ACCOUNT_ID, Currency.JPY, null, null));

        assertThat(result.created()).isZero();
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.skippedReasons())
                .singleElement()
                .satisfies(reason -> assertThat(reason.reason()).isEqualTo("Duplicate transaction"));
        verifyNoInteractions(commands);
    }

    @Test
    void abortStrategyRaisesTheStableImportConflictBeforeCreatingTheDuplicate() {
        ImportedTransactionDuplicateChecker duplicates =
                mock(ImportedTransactionDuplicateChecker.class);
        TransactionCommands commands = mock(TransactionCommands.class);
        when(duplicates.existsDuplicate(
                        USER_ID,
                        ACCOUNT_ID,
                        LocalDate.of(2026, 8, 9),
                        new BigDecimal("1200"),
                        "Mercari purchase"))
                .thenReturn(true);
        StatementImportCommitter committer =
                new StatementImportCommitter(
                        duplicates, commands, mock(MonthlySnapshotCommandService.class));

        assertThatThrownBy(
                        () ->
                                committer.commit(
                                        new CommitImportCommand(
                                                USER_ID, PREVIEW_ID, ACCOUNT_ID, null, null, "ABORT", null, null),
                                        preview(),
                                        new ImportedTransactionTarget(ACCOUNT_ID, Currency.JPY, null, null)))
                .isInstanceOf(ImportConflictException.class)
                .hasMessage("Duplicate detected for row row-1");
        verifyNoInteractions(commands);
    }

    @Test
    void skipsRowWhenItsDerivedIdempotencyKeyAlreadyExists() {
        ImportedTransactionDuplicateChecker duplicates =
                mock(ImportedTransactionDuplicateChecker.class);
        TransactionCommands commands = mock(TransactionCommands.class);
        when(duplicates.hasIdempotencyKey(USER_ID, "commit-key:import:row-1")).thenReturn(true);
        StatementImportCommitter committer =
                new StatementImportCommitter(
                        duplicates, commands, mock(MonthlySnapshotCommandService.class));

        var result =
                committer.commit(
                        new CommitImportCommand(
                                USER_ID, PREVIEW_ID, ACCOUNT_ID, null, null, "ALLOW", null, "commit-key"),
                        preview(),
                        new ImportedTransactionTarget(ACCOUNT_ID, Currency.JPY, null, null));

        assertThat(result.created()).isZero();
        assertThat(result.skippedReasons())
                .singleElement()
                .satisfies(
                        reason -> assertThat(reason.reason()).isEqualTo("Duplicate import idempotency key"));
        verifyNoInteractions(commands);
    }

    @Test
    void mapsLedgerCurrencyReviewToTheStableStatementSkipReason() {
        TransactionCommands commands = mock(TransactionCommands.class);
        StatementImportCommitter committer =
                new StatementImportCommitter(
                        mock(ImportedTransactionDuplicateChecker.class),
                        commands,
                        mock(MonthlySnapshotCommandService.class));

        var result =
                committer.commit(
                        new CommitImportCommand(
                                USER_ID, PREVIEW_ID, ACCOUNT_ID, null, null, "ALLOW", null, null),
                        preview("expense", "USD"),
                        new ImportedTransactionTarget(ACCOUNT_ID, Currency.JPY, null, null));

        assertThat(result.skippedReasons())
                .singleElement()
                .satisfies(
                        reason -> assertThat(reason.reason()).isEqualTo("Currency mismatch with account"));
        verifyNoInteractions(commands);
    }

    @Test
    void mapsLedgerCategoryReviewToTheStableStatementSkipReason() {
        TransactionCommands commands = mock(TransactionCommands.class);
        StatementImportCommitter committer =
                new StatementImportCommitter(
                        mock(ImportedTransactionDuplicateChecker.class),
                        commands,
                        mock(MonthlySnapshotCommandService.class));

        var result =
                committer.commit(
                        new CommitImportCommand(
                                USER_ID, PREVIEW_ID, ACCOUNT_ID, null, null, "ALLOW", null, null),
                        preview("income", "JPY"),
                        new ImportedTransactionTarget(
                                ACCOUNT_ID, Currency.JPY, UUID.randomUUID(), CategoryType.EXPENSE));

        assertThat(result.skippedReasons())
                .singleElement()
                .satisfies(
                        reason -> assertThat(reason.reason()).isEqualTo("Category type mismatch for income"));
        verifyNoInteractions(commands);
    }

    private ImportPreviewResult preview() {
        return preview("expense", "JPY");
    }

    private ImportPreviewResult preview(String type, String currency) {
        return new ImportPreviewResult(
                PREVIEW_ID,
                "parser-v1",
                null,
                null,
                List.of(
                        new ImportItemResult(
                                "row-1",
                                LocalDate.of(2026, 8, 9),
                                "Mercari purchase",
                                new BigDecimal("-1200"),
                                currency,
                                type,
                                null,
                                "2026/08/09 MERCARI -1200")),
                List.of());
    }
}
