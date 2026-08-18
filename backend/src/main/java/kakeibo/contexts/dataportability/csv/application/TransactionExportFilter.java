package kakeibo.contexts.dataportability.csv.application;

import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;

/** Carries the requested parameters for exporting transactions. */
public record TransactionExportFilter(
    LocalDate from,
    LocalDate to,
    UUID accountId,
    UUID categoryId,
    String type,
    ExportScope scope,
    ExportFormat format) {}
