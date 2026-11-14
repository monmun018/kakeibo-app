package kakeibo.contexts.imports.mufg.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.domain.source.BankSourceMode;

/** Represents one parsed CSV item projected for user review in import preview. */
public record MufgCsvPreviewItem(
        String rowId,
        String sourceRowHash,
        BankSourceMode sourceMode,
        BankFields bankFields,
        Proposal proposal,
        List<String> matchedRules,
        String duplicateStatus,
        List<String> warnings) {

    public record BankFields(
            LocalDate txnDate,
            String summary,
            String details,
            String counterpartyName,
            BigDecimal amount,
            String direction,
            BigDecimal runningBalance) {}

    public record Proposal(String type, UUID categoryId, UUID targetAccountId) {}
}
