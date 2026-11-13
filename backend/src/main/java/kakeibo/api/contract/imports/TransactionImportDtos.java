package kakeibo.api.contract.imports;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class TransactionImportDtos {

    public record ImportPreviewResponse(
            UUID previewId,
            String parserVersion,
            Metadata metadata,
            Stats stats,
            List<ImportItem> items,
            List<ImportWarning> warnings) {}

    public record Metadata(
            String accountLast4,
            String currency,
            LocalDate periodFrom,
            LocalDate periodTo,
            String rawTitle) {}

    public record Stats(
            int pageCount, int rawLines, int bodyLines, int parsedRows, int warningsCount) {}

    public record ImportItem(
            String id,
            LocalDate txnDate,
            String description,
            BigDecimal amountSigned,
            String currency,
            String type,
            BigDecimal runningBalance,
            String rawLine) {}

    public record ImportWarning(String code, String message, int rowIndex, String rawLine) {}

    public record ImportCommitRequest(
            @NotNull UUID previewId,
            @NotNull UUID accountId,
            UUID categoryId,
            String noteTemplate,
            String dedupeStrategy,
            List<String> selectedRowIds,
            String idempotencyKey) {}

    public record ImportCommitResponse(
            int created, int skipped, int warnings, List<SkippedReason> skippedReasons) {}

    public record SkippedReason(String rowId, String reason) {}

    public record ImportHistoryItem(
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

    public record ImportHistoryPageResponse(
            List<ImportHistoryItem> items, int page, int size, long total) {}

    public record ImportHistoryDetailResponse(
            UUID id,
            String parserVersion,
            String profile,
            UUID accountId,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt,
            ImportPreviewResponse preview) {}
}
