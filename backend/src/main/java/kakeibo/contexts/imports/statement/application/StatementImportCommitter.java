package kakeibo.contexts.imports.statement.application;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.CommitImportCommand;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportCommitResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportItemResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.SkippedReasonResult;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionDuplicateChecker;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver.ImportedTransactionTarget;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.Transaction.EntryReviewDecision;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import org.springframework.stereotype.Component;

/** Applies selection, validation, dedupe, and source mapping to reviewed statement rows. */
@Component
public class StatementImportCommitter {

    private static final int IDEMPOTENCY_KEY_MAX = 120;

    private final ImportedTransactionDuplicateChecker duplicates;
    private final TransactionCommands transactionCommands;

    /** Creates the committer from Ledger duplicate and transaction-mutation capabilities. */
    public StatementImportCommitter(
            ImportedTransactionDuplicateChecker duplicates, TransactionCommands transactionCommands) {
        this.duplicates = duplicates;
        this.transactionCommands = transactionCommands;
    }

    /**
     * Commits selected valid preview rows against Ledger transactions according to the configured
     * duplicate strategy.
     *
     * <p>Rows excluded by {@code command.selectedRowIds()} are ignored and omitted from result
     * counts. Selected rows missing required date/amount fields, or duplicates under {@code
     * DedupeStrategy.SKIP}, are skipped and recorded in the result; {@code DedupeStrategy.ALLOW}
     * imports duplicates, whereas {@code DedupeStrategy.ABORT} throws {@link IllegalStateException}
     * on the first duplicate. Because preceding rows are written sequentially via {@link
     * TransactionCommands}, callers must invoke this method within an active transaction if
     * aborting on a duplicate must roll back earlier committed rows.
     */
    public ImportCommitResult commit(
            CommitImportCommand command, ImportPreviewResult preview, ImportedTransactionTarget target) {
        Set<String> selected =
                command.selectedRowIds() != null ? new HashSet<>(command.selectedRowIds()) : null;
        DedupeStrategy dedupeStrategy = DedupeStrategy.from(command.dedupeStrategy());
        String idempotencyPrefix = normalizeIdempotencyKey(command.idempotencyKey());
        int created = 0;
        int skipped = 0;
        List<SkippedReasonResult> skippedReasons = new ArrayList<>();
        OffsetDateTime now = OffsetDateTime.now();

        for (ImportItemResult item : preview.items()) {
            if (selected != null && !selected.contains(item.id())) {
                continue;
            }
            if (item.txnDate() == null) {
                skippedReasons.add(new SkippedReasonResult(item.id(), "Missing transaction date"));
                skipped++;
                continue;
            }
            if (item.amountSigned() == null) {
                skippedReasons.add(new SkippedReasonResult(item.id(), "Missing amount"));
                skipped++;
                continue;
            }
            TransactionType txType = resolveImportType(item.type(), item.amountSigned());
            EntryReviewDecision review = target.review(txType, item.currency());
            if (review == EntryReviewDecision.CURRENCY_MISMATCH) {
                skippedReasons.add(new SkippedReasonResult(item.id(), "Currency mismatch with account"));
                skipped++;
                continue;
            }
            if (review == EntryReviewDecision.CATEGORY_MISMATCH) {
                skippedReasons.add(
                        new SkippedReasonResult(
                                item.id(), "Category type mismatch for " + txType.name().toLowerCase(Locale.ROOT)));
                skipped++;
                continue;
            }

            BigDecimal amount = item.amountSigned().abs();
            String note = trimNote(renderNote(command.noteTemplate(), item));
            String rowIdempotencyKey = null;
            if (idempotencyPrefix != null) {
                rowIdempotencyKey = importRowIdempotencyKey(idempotencyPrefix, item.id());
                if (duplicates.hasIdempotencyKey(command.userId(), rowIdempotencyKey)) {
                    skippedReasons.add(
                            new SkippedReasonResult(item.id(), "Duplicate import idempotency key"));
                    skipped++;
                    continue;
                }
            }

            boolean duplicate =
                    duplicates.existsDuplicate(
                            command.userId(), target.accountId(), item.txnDate(), amount, note);
            if (duplicate) {
                if (dedupeStrategy == DedupeStrategy.ABORT) {
                    throw new ImportConflictException("Duplicate detected for row " + item.id());
                }
                if (dedupeStrategy == DedupeStrategy.SKIP) {
                    skippedReasons.add(new SkippedReasonResult(item.id(), "Duplicate transaction"));
                    skipped++;
                    continue;
                }
            }

            transactionCommands.recordImportedTransaction(
                    new RecordImportedTransactionCommand(
                            command.userId(),
                            target.accountId(),
                            target.categoryId(),
                            txType,
                            new Money(amount, target.accountCurrency()),
                            item.txnDate(),
                            item.description(),
                            note,
                            PostingStatus.POSTED,
                            false,
                            rowIdempotencyKey,
                            now,
                            new TransactionSource(
                                    "pdf",
                                    "pdf_import",
                                    null,
                                    null,
                                    null,
                                    command.previewId(),
                                    null,
                                    item.id(),
                                    command.previewId() + ":" + item.id(),
                                    item.rawLine(),
                                    now,
                                    now)));
            created++;
        }

        return new ImportCommitResult(created, skipped, preview.warnings().size(), skippedReasons);
    }

    /** Resolves normalized import direction, falling back to the amount sign. */
    private TransactionType resolveImportType(String rawType, BigDecimal amountSigned) {
        if ("EXPENSE".equalsIgnoreCase(rawType)) {
            return TransactionType.EXPENSE;
        }
        if ("INCOME".equalsIgnoreCase(rawType)) {
            return TransactionType.INCOME;
        }
        return amountSigned != null && amountSigned.signum() < 0
                ? TransactionType.EXPENSE
                : TransactionType.INCOME;
    }

    /** Expands the two supported note placeholders against the reviewed row. */
    private String renderNote(String template, ImportItemResult item) {
        String base = (template == null || template.isBlank()) ? "{description}" : template;
        return base.replace("{description}", safe(item.description()))
                .replace("{rawLine}", safe(item.rawLine()))
                .trim();
    }

    /** Enforces Ledger's existing 500-character note limit. */
    private String trimNote(String note) {
        if (note == null) {
            return null;
        }
        return note.length() > 500 ? note.substring(0, 500) : note;
    }

    /** Normalizes and bounds the caller's commit-level idempotency key. */
    private String normalizeIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String normalized = rawKey.trim();
        if (normalized.length() > IDEMPOTENCY_KEY_MAX) {
            throw new IllegalArgumentException("idempotencyKey max length is 120");
        }
        return normalized;
    }

    /** Derives a bounded per-row idempotency key from the commit-level prefix. */
    private String importRowIdempotencyKey(String prefix, String rowId) {
        String key = prefix + ":import:" + rowId;
        if (key.length() > IDEMPOTENCY_KEY_MAX) {
            throw new IllegalArgumentException("idempotencyKey is too long for import commit");
        }
        return key;
    }

    /** Replaces nullable note template values without adding text to the result. */
    private String safe(String value) {
        return value == null ? "" : value;
    }

    private enum DedupeStrategy {
        SKIP,
        ABORT,
        ALLOW;

        /** Defaults blank or unknown caller values to the backward-compatible skip strategy. */
        static DedupeStrategy from(String raw) {
            if (raw == null || raw.isBlank()) {
                return SKIP;
            }
            return switch (raw.toUpperCase(Locale.ROOT)) {
                case "SKIP" -> SKIP;
                case "ABORT" -> ABORT;
                case "ALLOW" -> ALLOW;
                default -> SKIP;
            };
        }
    }
}
