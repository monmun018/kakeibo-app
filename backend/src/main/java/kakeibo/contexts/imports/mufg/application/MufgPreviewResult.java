package kakeibo.contexts.imports.mufg.application;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.domain.source.BankSourceMode;
import kakeibo.contexts.imports.mufg.domain.MufgCsvPreviewItem;

/**
 * Non-mutating preview of a parsed MUFG CSV upload, carrying row classification counts, proposed
 * items, file warnings, and the signed {@code previewToken} required to authorize commit.
 */
public record MufgPreviewResult(
    String previewId,
    String previewToken,
    UUID accountId,
    BankSourceMode sourceMode,
    int totalRows,
    int newRowsCount,
    int duplicateRowsCount,
    List<MufgCsvPreviewItem> items,
    List<String> fileWarnings) {}
