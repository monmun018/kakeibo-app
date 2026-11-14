package kakeibo.contexts.imports.statement.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory.IdentityUserView;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.CommitImportCommand;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportCommitResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportItemResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportMetadata;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportSourceFile;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportStats;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.PreviewImportCommand;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.NewSession;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.StoredSession;
import kakeibo.contexts.imports.statement.domain.ParseOptions;
import kakeibo.contexts.imports.statement.domain.ParseResult;
import kakeibo.contexts.imports.statement.domain.ParseStats;
import kakeibo.contexts.imports.statement.domain.ParseWarning;
import kakeibo.contexts.imports.statement.domain.ParsedTransaction;
import kakeibo.contexts.imports.statement.domain.ParsedTransaction.Type;
import kakeibo.contexts.imports.statement.domain.StatementMetadata;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver.ImportedTransactionTarget;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

class StatementImportCommandServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000101");
    private static final UUID PREVIEW_ID = UUID.fromString("00000000-0000-7000-8000-000000000102");
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-7000-8000-000000000103");
    private static final OffsetDateTime CREATED_AT =
            OffsetDateTime.parse("2026-08-12T09:00:00+09:00");

    @Test
    void previewMapsParserResultAndPersistsUserOwnedSession() {
        IdentityUserDirectory users = mock(IdentityUserDirectory.class);
        StatementParser parser = mock(StatementParser.class);
        StatementImportSessionRepository sessions = mock(StatementImportSessionRepository.class);
        when(users.findUserById(USER_ID)).thenReturn(Optional.of(new IdentityUserView(USER_ID, "JPY")));
        when(parser.parse(any(), any(), any()))
                .thenReturn(
                        new ParseResult(
                                new StatementMetadata(
                                        "Mobile Suica",
                                        "1234",
                                        "JPY",
                                        LocalDate.of(2026, 8, 1),
                                        LocalDate.of(2026, 8, 31),
                                        "1.0",
                                        "Suica statement"),
                                List.of(
                                        new ParsedTransaction(
                                                LocalDate.of(2026, 8, 9),
                                                "Mercari",
                                                new BigDecimal("-1200"),
                                                "JPY",
                                                Type.EXPENSE,
                                                null,
                                                "08/09 Mercari 1,200")),
                                List.of(
                                        new ParseWarning(
                                                ParseWarning.Code.ROW_DATE_UNPARSEABLE, "Cannot parse date", 1, "bad row")),
                                new ParseStats(1, 5, 1, 1, 0),
                                "parser-v1"));
        ImportPreviewResult persistedPreview =
                new ImportPreviewResult(
                        PREVIEW_ID,
                        "parser-v1",
                        new ImportMetadata(
                                "1234",
                                "JPY",
                                LocalDate.of(2026, 8, 1),
                                LocalDate.of(2026, 8, 31),
                                "Suica statement"),
                        new ImportStats(1, 5, 1, 1, 1),
                        List.of(
                                new ImportItemResult(
                                        "row-0",
                                        LocalDate.of(2026, 8, 9),
                                        "Mercari",
                                        new BigDecimal("-1200"),
                                        "JPY",
                                        "EXPENSE",
                                        null,
                                        "08/09 Mercari 1,200")),
                        List.of(
                                new StatementImportCommandService.ImportWarningResult(
                                        "ROW_DATE_UNPARSEABLE", "Cannot parse date", 1, "bad row")));
        when(sessions.save(any()))
                .thenReturn(
                        new StoredSession(
                                PREVIEW_ID,
                                null,
                                "parser-v1",
                                "SUICA",
                                CREATED_AT,
                                CREATED_AT.plusHours(24),
                                persistedPreview));

        StatementImportCommandService service =
                new StatementImportCommandService(
                        users,
                        parser,
                        sessions,
                        mock(ImportedTransactionTargetResolver.class),
                        mock(StatementImportCommitter.class));

        ImportPreviewResult result =
                service.preview(
                        new PreviewImportCommand(
                                USER_ID,
                                new ImportSourceFile("suica.pdf", "application/pdf", new byte[] {1, 2, 3}),
                                "suica",
                                "ja-JP",
                                "jpy",
                                true,
                                false));

        assertThat(result).isEqualTo(persistedPreview);
        ArgumentCaptor<ParseOptions> optionsCaptor = ArgumentCaptor.forClass(ParseOptions.class);
        verify(parser)
                .parse(any(), ArgumentMatchers.eq("suica.pdf"), optionsCaptor.capture());
        assertThat(optionsCaptor.getValue().profileHint()).isEqualTo("SUICA");
        assertThat(optionsCaptor.getValue().defaultCurrency()).isEqualTo("JPY");
        assertThat(optionsCaptor.getValue().strictHeaderMatch()).isTrue();
        assertThat(optionsCaptor.getValue().allowBalanceColumn()).isFalse();
        ArgumentCaptor<NewSession> sessionCaptor = ArgumentCaptor.forClass(NewSession.class);
        verify(sessions).save(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().userId()).isEqualTo(USER_ID);
        assertThat(sessionCaptor.getValue().profile()).isEqualTo("SUICA");
        assertThat(sessionCaptor.getValue().preview().items()).hasSize(1);
        assertThat(sessionCaptor.getValue().preview().warnings()).hasSize(1);
        assertThat(sessionCaptor.getValue().rawBytes()).containsExactly(1, 2, 3);
    }

    @Test
    void commitResolvesLedgerReferencesAndAssignsTheAcceptedAccountToHistory() {
        StatementImportSessionRepository sessions = mock(StatementImportSessionRepository.class);
        ImportedTransactionTargetResolver targets = mock(ImportedTransactionTargetResolver.class);
        StatementImportCommitter committer = mock(StatementImportCommitter.class);
        ImportPreviewResult preview =
                new ImportPreviewResult(PREVIEW_ID, "parser-v1", null, null, List.of(), List.of());
        when(sessions.findActive(any(), any(), any()))
                .thenReturn(
                        Optional.of(
                                new StoredSession(
                                        PREVIEW_ID,
                                        null,
                                        "parser-v1",
                                        "SUICA",
                                        CREATED_AT,
                                        CREATED_AT.plusHours(24),
                                        preview)));
        ImportedTransactionTarget target =
                new ImportedTransactionTarget(ACCOUNT_ID, Currency.JPY, null, null);
        when(targets.resolve(USER_ID, ACCOUNT_ID, null)).thenReturn(target);
        when(committer.commit(any(), any(), any()))
                .thenReturn(new ImportCommitResult(1, 0, 0, List.of()));
        StatementImportCommandService service =
                new StatementImportCommandService(
                        mock(IdentityUserDirectory.class),
                        mock(StatementParser.class),
                        sessions,
                        targets,
                        committer);
        CommitImportCommand command =
                new CommitImportCommand(
                        USER_ID, PREVIEW_ID, ACCOUNT_ID, null, null, "SKIP", null, "commit-key");

        ImportCommitResult result = service.commit(command);

        assertThat(result.created()).isEqualTo(1);
        verify(committer).commit(command, preview, target);
        verify(sessions).assignAccount(PREVIEW_ID, USER_ID, ACCOUNT_ID);
    }
}
