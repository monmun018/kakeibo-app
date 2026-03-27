package com.example.kakeibo.contexts.imports.application;

import com.example.kakeibo.contexts.imports.application.port.ImportWorkflowPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class TransactionImportApplicationService {

    private final ImportWorkflowPort importWorkflowPort;

    public TransactionImportApplicationService(ImportWorkflowPort importWorkflowPort) {
        this.importWorkflowPort = importWorkflowPort;
    }

    public ImportPreviewResult preview(PreviewImportCommand command) {
        return importWorkflowPort.preview(command);
    }

    public ImportCommitResult commit(CommitImportCommand command) {
        return importWorkflowPort.commit(command);
    }

    public ImportHistoryResult history(ImportHistoryQuery query) {
        return importWorkflowPort.history(query);
    }

    public ImportHistoryDetailResult historyDetail(ImportHistoryDetailQuery query) {
        return importWorkflowPort.historyDetail(query);
    }

    public record ImportSourceFile(
            String fileName,
            String contentType,
            byte[] bytes) {
    }

    public record PreviewImportCommand(
            UUID userId,
            ImportSourceFile file,
            String profileHint,
            String locale,
            String defaultCurrency,
            Boolean strictHeaderMatch,
            Boolean allowBalanceColumn) {
    }

    public record CommitImportCommand(
            UUID userId,
            UUID previewId,
            UUID accountId,
            UUID categoryId,
            String noteTemplate,
            String dedupeStrategy,
            List<String> selectedRowIds,
            String idempotencyKey) {
    }

    public record ImportHistoryQuery(UUID userId, int page, int size) {
    }

    public record ImportHistoryDetailQuery(UUID userId, UUID sessionId) {
    }

    public record ImportMetadata(
            String accountLast4,
            String currency,
            LocalDate periodFrom,
            LocalDate periodTo,
            String rawTitle) {
    }

    public record ImportStats(
            int pageCount,
            int rawLines,
            int bodyLines,
            int parsedRows,
            int warningsCount) {
    }

    public record ImportItemResult(
            String id,
            LocalDate txnDate,
            String description,
            BigDecimal amountSigned,
            String currency,
            String type,
            BigDecimal runningBalance,
            String rawLine) {
    }

    public record ImportWarningResult(
            String code,
            String message,
            int rowIndex,
            String rawLine) {
    }

    public record ImportPreviewResult(
            UUID previewId,
            String parserVersion,
            ImportMetadata metadata,
            ImportStats stats,
            List<ImportItemResult> items,
            List<ImportWarningResult> warnings) {
    }

    public record SkippedReasonResult(String rowId, String reason) {
    }

    public record ImportCommitResult(
            int created,
            int skipped,
            int warnings,
            List<SkippedReasonResult> skippedReasons) {
    }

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
            OffsetDateTime expiresAt) {
    }

    public record ImportHistoryResult(List<ImportHistoryItemResult> items, int page, int size, long total) {
    }

    public record ImportHistoryDetailResult(
            UUID id,
            String parserVersion,
            String profile,
            UUID accountId,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt,
            ImportPreviewResult preview) {
    }
}
