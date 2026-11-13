package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportMetadata;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportStats;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.PreviewImportCommand;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryItemResult;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryQuery;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryResult;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

class TransactionImportControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000301");
    private static final UUID SESSION_ID = UUID.fromString("00000000-0000-7000-8000-000000000302");

    @Test
    void previewKeepsMultipartAndOptionMappingOnTheCommandBoundary() {
        StatementImportCommandService commands = mock(StatementImportCommandService.class);
        StatementImportQueryService queries = mock(StatementImportQueryService.class);
        when(commands.preview(any()))
                .thenReturn(
                        new ImportPreviewResult(
                                SESSION_ID,
                                "parser-v1",
                                new ImportMetadata("1234", "JPY", null, null, "Suica statement"),
                                new ImportStats(1, 3, 1, 1, 0),
                                List.of(),
                                List.of()));
        TransactionImportController controller = new TransactionImportController(commands, queries);

        var response =
                controller.preview(
                        principal(),
                        new MockMultipartFile("file", "suica.pdf", "application/pdf", new byte[] {1, 2, 3}),
                        "SUICA",
                        "ja-JP",
                        "JPY",
                        true,
                        false);

        assertThat(response.getBody().previewId()).isEqualTo(SESSION_ID);
        assertThat(response.getBody().metadata().rawTitle()).isEqualTo("Suica statement");
        ArgumentCaptor<PreviewImportCommand> command =
                ArgumentCaptor.forClass(PreviewImportCommand.class);
        verify(commands).preview(command.capture());
        assertThat(command.getValue().userId()).isEqualTo(USER_ID);
        assertThat(command.getValue().file().fileName()).isEqualTo("suica.pdf");
        assertThat(command.getValue().file().bytes()).containsExactly(1, 2, 3);
        assertThat(command.getValue().strictHeaderMatch()).isTrue();
        assertThat(command.getValue().allowBalanceColumn()).isFalse();
    }

    @Test
    void historyUsesTheQueryBoundaryAndPreservesThePageShape() {
        StatementImportCommandService commands = mock(StatementImportCommandService.class);
        StatementImportQueryService queries = mock(StatementImportQueryService.class);
        OffsetDateTime createdAt = OffsetDateTime.parse("2026-08-12T11:00:00+09:00");
        when(queries.history(any()))
                .thenReturn(
                        new ImportHistoryResult(
                                List.of(
                                        new ImportHistoryItemResult(
                                                SESSION_ID,
                                                "parser-v1",
                                                "SUICA",
                                                null,
                                                "Suica statement",
                                                "JPY",
                                                1,
                                                0,
                                                createdAt,
                                                createdAt.plusHours(24))),
                                2,
                                10,
                                21));
        TransactionImportController controller = new TransactionImportController(commands, queries);

        var response = controller.history(principal(), 2, 10);

        assertThat(response.getBody().items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.id()).isEqualTo(SESSION_ID);
                            assertThat(item.title()).isEqualTo("Suica statement");
                        });
        assertThat(response.getBody().page()).isEqualTo(2);
        assertThat(response.getBody().total()).isEqualTo(21);
        ArgumentCaptor<ImportHistoryQuery> query = ArgumentCaptor.forClass(ImportHistoryQuery.class);
        verify(queries).history(query.capture());
        assertThat(query.getValue()).isEqualTo(new ImportHistoryQuery(USER_ID, 2, 10));
    }

    private UserPrincipal principal() {
        return new UserPrincipal(USER_ID, "user@example.test", "USER");
    }
}
