package kakeibo.contexts.imports.statement.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.SessionPage;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.StoredSession;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serves Statement Import history pages and retained preview details. */
@Service
public class StatementImportQueryService {
    private final StatementImportSessionRepository sessions;

    /** Creates the query boundary over the storage-neutral session contract. */
    public StatementImportQueryService(StatementImportSessionRepository sessions) {
        this.sessions = sessions;
    }

    /** Returns a bounded page of the requesting user's retained import sessions. */
    @Transactional(readOnly = true)
    public ImportHistoryResult history(ImportHistoryQuery query) {
        int safePage = Math.max(query.page(), 0);
        int safeSize = Math.min(Math.max(query.size(), 1), 100);
        SessionPage page = sessions.findHistory(query.userId(), safePage, safeSize);
        return new ImportHistoryResult(
                page.items().stream().map(this::toHistoryItem).toList(),
                page.page(),
                page.size(),
                page.total());
    }

    /** Restores one retained import preview owned by the requesting user. */
    @Transactional(readOnly = true)
    public ImportHistoryDetailResult historyDetail(ImportHistoryDetailQuery query) {
        StoredSession session =
                sessions
                        .findById(query.sessionId(), query.userId())
                        .orElseThrow(() -> new NotFoundException("Import history record not found"));
        return new ImportHistoryDetailResult(
                session.id(),
                session.parserVersion(),
                session.profile(),
                session.accountId(),
                session.createdAt(),
                session.expiresAt(),
                session.preview());
    }

    /** Derives the summary fields from the retained preview without exposing persistence JSON. */
    private ImportHistoryItemResult toHistoryItem(StoredSession session) {
        ImportPreviewResult preview = session.preview();
        return new ImportHistoryItemResult(
                session.id(),
                session.parserVersion(),
                session.profile(),
                session.accountId(),
                preview.metadata().rawTitle(),
                preview.metadata().currency(),
                preview.stats().parsedRows(),
                preview.stats().warningsCount(),
                session.createdAt(),
                session.expiresAt());
    }

    /** Identifies a bounded user-owned history page. */
    public record ImportHistoryQuery(UUID userId, int page, int size) {}

    /** Identifies one user-owned retained session. */
    public record ImportHistoryDetailQuery(UUID userId, UUID sessionId) {}

    /** Carries one compact retained-session summary. */
    public record ImportHistoryItemResult(
            UUID id,
            String parserVersion,
            String profile,
            UUID accountId,
            String title,
            String currency,
            int parsedRows,
            int warningsCount,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt) {}

    /** Carries a bounded page of retained-session summaries. */
    public record ImportHistoryResult(
            List<ImportHistoryItemResult> items, int page, int size, long total) {}

    /** Carries one retained session together with its original preview. */
    public record ImportHistoryDetailResult(
            UUID id,
            String parserVersion,
            String profile,
            UUID accountId,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt,
            ImportPreviewResult preview) {}
}
