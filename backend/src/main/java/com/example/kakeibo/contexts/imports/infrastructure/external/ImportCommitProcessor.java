package com.example.kakeibo.contexts.imports.infrastructure.external;

import com.example.kakeibo.api.error.ImportConflictException;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountEntity;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.CommitImportCommand;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportCommitResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportItemResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportPreviewResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.SkippedReasonResult;
import com.example.kakeibo.contexts.reporting.application.MonthlyReportSnapshotApplicationService;
import com.example.kakeibo.contexts.transactions.application.CanonicalTransactionApplicationService;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
class ImportCommitProcessor {

    private static final int IDEMPOTENCY_KEY_MAX = 120;

    private final TransactionRepository transactionRepository;
    private final CanonicalTransactionApplicationService canonicalTransactionApplicationService;
    private final MonthlyReportSnapshotApplicationService monthlyReportSnapshotService;

    ImportCommitProcessor(
            TransactionRepository transactionRepository,
            CanonicalTransactionApplicationService canonicalTransactionApplicationService,
            MonthlyReportSnapshotApplicationService monthlyReportSnapshotService) {
        this.transactionRepository = transactionRepository;
        this.canonicalTransactionApplicationService = canonicalTransactionApplicationService;
        this.monthlyReportSnapshotService = monthlyReportSnapshotService;
    }

    ImportCommitResult commit(
            CommitImportCommand command,
            ImportPreviewResult preview,
            AccountEntity account,
            CategoryEntity category) {
        Set<String> selected = command.selectedRowIds() != null ? new HashSet<>(command.selectedRowIds()) : null;
        DedupeStrategy dedupeStrategy = DedupeStrategy.from(command.dedupeStrategy());
        String idempotencyPrefix = normalizeIdempotencyKey(command.idempotencyKey());
        int created = 0;
        int skipped = 0;
        Set<java.time.LocalDate> affectedTxnDates = new HashSet<>();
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
            if (!account.getCurrency().equalsIgnoreCase(item.currency())) {
                skippedReasons.add(new SkippedReasonResult(item.id(), "Currency mismatch with account"));
                skipped++;
                continue;
            }

            ReadTransactionType txType = resolveImportType(item.type(), item.amountSigned());
            if (category != null && !categoryMatchesType(category, txType.value())) {
                skippedReasons.add(new SkippedReasonResult(item.id(), "Category type mismatch for " + txType.value()));
                skipped++;
                continue;
            }

            BigDecimal amount = item.amountSigned().abs();
            String note = trimNote(renderNote(command.noteTemplate(), item));
            String rowIdempotencyKey = null;
            if (idempotencyPrefix != null) {
                rowIdempotencyKey = importRowIdempotencyKey(idempotencyPrefix, item.id());
                if (transactionRepository.findByUserIdAndIdempotencyKey(command.userId(), rowIdempotencyKey).isPresent()) {
                    skippedReasons.add(new SkippedReasonResult(item.id(), "Duplicate import idempotency key"));
                    skipped++;
                    continue;
                }
            }

            boolean duplicate = transactionRepository.existsDuplicate(
                    command.userId(), account.getId(), item.txnDate(), amount, note);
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

            canonicalTransactionApplicationService.create(new CanonicalTransactionApplicationService.TransactionCreateCommand(
                    command.userId(),
                    account.getId(),
                    null,
                    category != null ? category.getId() : null,
                    txType,
                    amount,
                    Currency.of(account.getCurrency()),
                    item.txnDate(),
                    item.description(),
                    note,
                    "posted",
                    false,
                    rowIdempotencyKey,
                    now,
                    new CanonicalTransactionApplicationService.SourceMetadataCommand(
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
            affectedTxnDates.add(item.txnDate());
            created++;
        }

        if (created > 0) {
            monthlyReportSnapshotService.rebuildMonths(command.userId(), affectedTxnDates);
        }

        return new ImportCommitResult(created, skipped, preview.warnings().size(), skippedReasons);
    }

    private boolean categoryMatchesType(CategoryEntity category, String type) {
        if (type == null || category.getType() == null) {
            return true;
        }
        return category.getType().equalsIgnoreCase(type);
    }

    private ReadTransactionType resolveImportType(String rawType, BigDecimal amountSigned) {
        if ("EXPENSE".equalsIgnoreCase(rawType) || (rawType != null && rawType.equalsIgnoreCase("expense"))) {
            return ReadTransactionType.EXPENSE;
        }
        if ("INCOME".equalsIgnoreCase(rawType) || (rawType != null && rawType.equalsIgnoreCase("income"))) {
            return ReadTransactionType.INCOME;
        }
        return amountSigned != null && amountSigned.signum() < 0 ? ReadTransactionType.EXPENSE : ReadTransactionType.INCOME;
    }

    private String renderNote(String template, ImportItemResult item) {
        String base = (template == null || template.isBlank()) ? "{description}" : template;
        return base.replace("{description}", safe(item.description()))
                .replace("{rawLine}", safe(item.rawLine()))
                .trim();
    }

    private String trimNote(String note) {
        if (note == null) {
            return null;
        }
        return note.length() > 500 ? note.substring(0, 500) : note;
    }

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

    private String importRowIdempotencyKey(String prefix, String rowId) {
        String key = prefix + ":import:" + rowId;
        if (key.length() > IDEMPOTENCY_KEY_MAX) {
            throw new IllegalArgumentException("idempotencyKey is too long for import commit");
        }
        return key;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private enum DedupeStrategy {
        SKIP,
        ABORT,
        ALLOW;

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
