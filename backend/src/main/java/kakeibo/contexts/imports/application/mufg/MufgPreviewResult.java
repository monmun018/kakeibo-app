package kakeibo.contexts.imports.application.mufg;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.domain.mufg.MufgCsvPreviewItem;
import kakeibo.contexts.imports.domain.source.BankSourceMode;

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
