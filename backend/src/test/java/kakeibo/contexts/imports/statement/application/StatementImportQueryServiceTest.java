package kakeibo.contexts.imports.statement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryDetailQuery;
import kakeibo.contexts.imports.statement.application.StatementImportQueryService.ImportHistoryQuery;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.SessionPage;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.StoredSession;
import org.junit.jupiter.api.Test;

class StatementImportQueryServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000201");
    private static final UUID SESSION_ID = UUID.fromString("00000000-0000-7000-8000-000000000202");
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-7000-8000-000000000203");
    private static final OffsetDateTime CREATED_AT =
            OffsetDateTime.parse("2026-08-12T10:00:00+09:00");

    @Test
    void historyClampsPagingAndMapsStoredSessions() {
        StatementImportSessionRepository sessions = mock(StatementImportSessionRepository.class);
        StoredSession stored = storedSession();
        when(sessions.findHistory(USER_ID, 0, 100))
                .thenReturn(new SessionPage(List.of(stored), 0, 100, 1));
        StatementImportQueryService service = new StatementImportQueryService(sessions);

        var result = service.history(new ImportHistoryQuery(USER_ID, -3, 999));

        verify(sessions).findHistory(USER_ID, 0, 100);
        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(100);
        assertThat(result.total()).isEqualTo(1);
        assertThat(result.items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.id()).isEqualTo(SESSION_ID);
                            assertThat(item.accountId()).isEqualTo(ACCOUNT_ID);
                            assertThat(item.title()).isEqualTo("Suica statement");
                            assertThat(item.parsedRows()).isEqualTo(2);
                        });
    }

    @Test
    void historyDetailRestoresThePersistedPreview() {
        StatementImportSessionRepository sessions = mock(StatementImportSessionRepository.class);
        StoredSession stored = storedSession();
        when(sessions.findById(SESSION_ID, USER_ID)).thenReturn(Optional.of(stored));
        StatementImportQueryService service = new StatementImportQueryService(sessions);

        var result = service.historyDetail(new ImportHistoryDetailQuery(USER_ID, SESSION_ID));

        assertThat(result.id()).isEqualTo(SESSION_ID);
        assertThat(result.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(result.preview()).isSameAs(stored.preview());
    }

    private StoredSession storedSession() {
        ImportPreviewResult preview =
                new ImportPreviewResult(
                        SESSION_ID,
                        "parser-v1",
                        new StatementImportCommandService.ImportMetadata(
                                "1234", null, null, null, "Suica statement"),
                        new StatementImportCommandService.ImportStats(1, 3, 2, 2, 0),
                        List.of(),
                        List.of());
        return new StoredSession(
                SESSION_ID,
                ACCOUNT_ID,
                "parser-v1",
                "SUICA",
                CREATED_AT,
                CREATED_AT.plusHours(24),
                preview);
    }
}
