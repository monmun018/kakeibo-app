package kakeibo.api.contract.imports;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.accounts.AccountDtos.AccountResponse;
import kakeibo.api.contract.imports.BankImportRuleDtos.BankImportRuleResponse;
import kakeibo.api.contract.imports.BankImportRuleDtos.BankImportRuleTemplateResponse;
import kakeibo.contexts.imports.domain.mufg.MufgCsvPreviewItem;

public class MufgImportDtos {

    public record MufgSetupResponse(
            List<AccountResponse> eligibleAccounts,
            List<BankImportRuleResponse> availableRules,
            List<BankImportRuleTemplateResponse> availableTemplates,
            boolean ready) {}

    public record MufgPreviewResponse(
            String previewId,
            String previewToken,
            UUID accountId,
            String sourceMode,
            int totalRows,
            int newRowsCount,
            int duplicateRowsCount,
            List<MufgCsvPreviewItem> items,
            List<String> fileWarnings) {}

    public record MufgCommitRequest(
            @NotBlank String previewToken,
            @NotNull UUID accountId,
            @NotBlank String sourceMode,
            @NotNull List<MufgCommitItemDto> items,
            String dedupeStrategy) {

        public MufgCommitRequest(
                String previewToken, UUID accountId, String sourceMode, List<MufgCommitItemDto> items) {
            this(previewToken, accountId, sourceMode, items, "SKIP");
        }
    }

    public record MufgCommitItemDto(
            String rowId,
            @NotBlank String sourceRowHash,
            @NotBlank String type,
            UUID categoryId,
            UUID targetAccountId,
            String notes,
            MufgCsvPreviewItem.BankFields bankFields) {}

    public record MufgCommitResponse(
            int committedCount,
            int skippedDuplicateCount,
            boolean sourceRecoveryPending,
            List<UUID> transactionIds) {

        public MufgCommitResponse(
                int committedCount, int skippedDuplicateCount, List<UUID> transactionIds) {
            this(committedCount, skippedDuplicateCount, false, transactionIds);
        }
    }

    public record MufgResetRequest(
            @NotNull UUID accountId, @NotNull UUID transactionId, @NotBlank String sourceDocumentRef) {}

    public record MufgResetResponse(UUID transactionId, String message) {}
}
