package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.accounts.AccountDtos.AccountResponse;
import kakeibo.api.contract.imports.BankImportRuleDtos.BankImportRuleResponse;
import kakeibo.api.contract.imports.BankImportRuleDtos.BankImportRuleTemplateResponse;
import kakeibo.api.contract.imports.MufgImportDtos.MufgCommitRequest;
import kakeibo.api.contract.imports.MufgImportDtos.MufgCommitResponse;
import kakeibo.api.contract.imports.MufgImportDtos.MufgPreviewResponse;
import kakeibo.api.contract.imports.MufgImportDtos.MufgResetRequest;
import kakeibo.api.contract.imports.MufgImportDtos.MufgResetResponse;
import kakeibo.api.contract.imports.MufgImportDtos.MufgSetupResponse;
import kakeibo.api.mapper.AccountTypeMapper;
import kakeibo.api.mapper.CurrencyMapper;
import kakeibo.contexts.imports.domain.source.BankSourceMode;
import kakeibo.contexts.imports.mufg.application.MufgCommitResult;
import kakeibo.contexts.imports.mufg.application.MufgImportService;
import kakeibo.contexts.imports.mufg.application.MufgImportService.MufgCommitItemRequest;
import kakeibo.contexts.imports.mufg.application.MufgPreviewResult;
import kakeibo.contexts.imports.mufg.application.MufgResetResult;
import kakeibo.contexts.imports.mufg.application.MufgSetupQueryService;
import kakeibo.contexts.imports.mufg.application.MufgSetupQueryService.MufgSetupInfo;
import kakeibo.contexts.imports.rules.application.RuleConditionJsonMapper;
import kakeibo.contexts.imports.rules.domain.BankImportRule;
import kakeibo.contexts.imports.rules.domain.BankImportRuleTemplate;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Authenticated REST boundary for MUFG statement import setup, preview, commit, and reset
 * operations.
 */
@RestController
@RequestMapping("/banks/mufg")
public class MufgImportController {

    private final MufgSetupQueryService setupQueries;
    private final MufgImportService importService;

    /** Creates the controller backed by {@code setupQueries} and {@code importService}. */
    public MufgImportController(
            MufgSetupQueryService setupQueries, MufgImportService importService) {
        this.setupQueries = setupQueries;
        this.importService = importService;
    }

    @GetMapping("/setup")
    public ResponseEntity<MufgSetupResponse> getSetup(
            @AuthenticationPrincipal UserPrincipal principal) {
        MufgSetupInfo info = setupQueries.getSetupInfo(principal.id());

        List<AccountResponse> eligible =
                info.eligibleAccounts().stream().map(this::toAccountResponse).toList();
        List<BankImportRuleResponse> rules =
                info.availableRules().stream().map(this::toRuleResponse).toList();
        List<BankImportRuleTemplateResponse> templates =
                info.availableTemplates().stream().map(this::toTemplateResponse).toList();

        return ResponseEntity.ok(new MufgSetupResponse(eligible, rules, templates, info.ready()));
    }

    @PostMapping(value = "/imports/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MufgPreviewResponse> preview(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("accountId") UUID accountId,
            @RequestParam(value = "sourceMode", defaultValue = "STRICT") String sourceModeStr,
            @RequestPart("file") MultipartFile file) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("MUFG CSV file is required");
        }

        BankSourceMode mode = BankSourceMode.fromName(sourceModeStr);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not read uploaded file: " + e.getMessage(), e);
        }

        MufgPreviewResult result = importService.preview(principal.id(), accountId, mode, bytes);

        return ResponseEntity.ok(
                new MufgPreviewResponse(
                        result.previewId(),
                        result.previewToken(),
                        result.accountId(),
                        result.sourceMode().name(),
                        result.totalRows(),
                        result.newRowsCount(),
                        result.duplicateRowsCount(),
                        result.items(),
                        result.fileWarnings()));
    }

    @PostMapping("/imports/commit")
    public ResponseEntity<MufgCommitResponse> commit(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody MufgCommitRequest request) {
        BankSourceMode mode = BankSourceMode.fromName(request.sourceMode());
        List<MufgCommitItemRequest> items =
                request.items().stream()
                        .map(
                                i ->
                                        new MufgCommitItemRequest(
                                                i.rowId(),
                                                i.sourceRowHash(),
                                                i.type(),
                                                i.categoryId(),
                                                i.targetAccountId(),
                                                i.notes(),
                                                i.bankFields()))
                        .toList();

        MufgCommitResult result =
                importService.commit(
                        principal.id(),
                        request.accountId(),
                        mode,
                        request.previewToken(),
                        items,
                        request.dedupeStrategy());

        return ResponseEntity.ok(
                new MufgCommitResponse(
                        result.committedCount(),
                        result.skippedDuplicateCount(),
                        result.sourceRecoveryPending(),
                        result.transactionIds()));
    }

    @PostMapping("/imports/reset")
    public ResponseEntity<MufgResetResponse> reset(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody MufgResetRequest request) {
        MufgResetResult result =
                importService.resetFromSource(
                        principal.id(),
                        request.accountId(),
                        request.transactionId(),
                        request.sourceDocumentRef());

        return ResponseEntity.ok(new MufgResetResponse(result.transactionId(), result.message()));
    }

    private AccountResponse toAccountResponse(AccountResult a) {
        return new AccountResponse(
                a.id(),
                a.userId(),
                a.name(),
                AccountTypeMapper.toDto(a.type()),
                CurrencyMapper.toDto(a.currency()),
                a.icon(),
                a.color(),
                a.startingBalance(),
                a.startingBalanceAt(),
                a.currentBalance(),
                a.createdAt(),
                a.updatedAt(),
                a.providerCode());
    }

    private BankImportRuleResponse toRuleResponse(BankImportRule rule) {
        return new BankImportRuleResponse(
                rule.id(),
                rule.userId(),
                rule.providerCode(),
                rule.sourceAccountId(),
                rule.name(),
                rule.enabled(),
                rule.priority(),
                RuleConditionJsonMapper.toNode(rule.condition()),
                rule.action().kind().value(),
                rule.action().suggestedCategoryId(),
                rule.action().suggestedTargetAccountId(),
                rule.action().suggestedTargetProviderCode(),
                rule.action().applicationMode().value(),
                rule.createdAt(),
                rule.updatedAt());
    }

    private BankImportRuleTemplateResponse toTemplateResponse(BankImportRuleTemplate template) {
        return new BankImportRuleTemplateResponse(
                template.key(),
                template.providerCode(),
                template.name(),
                template.description(),
                RuleConditionJsonMapper.toNode(template.condition()),
                template.action().kind().value(),
                template.action().suggestedCategoryId(),
                template.action().suggestedTargetAccountId(),
                template.action().suggestedTargetProviderCode(),
                template.action().applicationMode().value(),
                template.priority());
    }
}
