package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.imports.BankImportRuleDtos.BankImportRuleResponse;
import kakeibo.api.contract.imports.BankImportRuleDtos.BankImportRuleTemplateResponse;
import kakeibo.api.contract.imports.BankImportRuleDtos.CreateRuleRequest;
import kakeibo.api.contract.imports.BankImportRuleDtos.UpdateRuleRequest;
import kakeibo.contexts.imports.rules.application.BankImportRuleService;
import kakeibo.contexts.imports.rules.application.RuleConditionJsonMapper;
import kakeibo.contexts.imports.rules.domain.BankImportRule;
import kakeibo.contexts.imports.rules.domain.BankImportRuleTemplate;
import kakeibo.contexts.imports.rules.domain.RuleAction;
import kakeibo.contexts.imports.rules.domain.RuleActionKind;
import kakeibo.contexts.imports.rules.domain.RuleApplicationMode;
import kakeibo.contexts.imports.rules.domain.RuleCondition;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated REST boundary for listing, creating, updating, toggling templates, and deleting
 * MUFG bank import categorization/matching rules.
 */
@RestController
@RequestMapping("/banks/mufg")
public class BankImportRuleController {

    private static final short MUFG_PROVIDER_CODE = 101;

    private final BankImportRuleService ruleService;

    /** Creates the controller backed by {@code ruleService}. */
    public BankImportRuleController(BankImportRuleService ruleService) {
        this.ruleService = ruleService;
    }

    @GetMapping("/rules")
    public ResponseEntity<List<BankImportRuleResponse>> listRules(
            @AuthenticationPrincipal UserPrincipal principal) {
        List<BankImportRuleResponse> list =
                ruleService.listRules(principal.id(), MUFG_PROVIDER_CODE).stream()
                        .map(this::toResponse)
                        .toList();
        return ResponseEntity.ok(list);
    }

    @PostMapping("/rules")
    public ResponseEntity<BankImportRuleResponse> createRule(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateRuleRequest request) {
        RuleCondition condition = RuleConditionJsonMapper.fromNode(request.condition());
        RuleAction action =
                new RuleAction(
                        RuleActionKind.fromValue(request.actionKind()),
                        request.suggestedCategoryId(),
                        request.suggestedTargetAccountId(),
                        request.suggestedTargetProviderCode(),
                        RuleApplicationMode.fromValue(request.applicationMode()));

        BankImportRule created =
                ruleService.createRule(
                        principal.id(),
                        MUFG_PROVIDER_CODE,
                        request.sourceAccountId(),
                        request.name(),
                        request.enabled() != null ? request.enabled() : true,
                        request.priority() != null ? request.priority() : 0,
                        condition,
                        action);
        return ResponseEntity.ok(toResponse(created));
    }

    @PatchMapping("/rules/{ruleId}")
    public ResponseEntity<BankImportRuleResponse> updateRule(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("ruleId") UUID ruleId,
            @Valid @RequestBody UpdateRuleRequest request) {
        RuleCondition condition =
                request.condition() != null ? RuleConditionJsonMapper.fromNode(request.condition()) : null;

        RuleAction action = null;
        if (request.actionKind() != null || request.applicationMode() != null) {
            BankImportRule current = ruleService.getRule(principal.id(), ruleId);
            RuleActionKind kind =
                    request.actionKind() != null
                            ? RuleActionKind.fromValue(request.actionKind())
                            : current.action().kind();
            RuleApplicationMode mode =
                    request.applicationMode() != null
                            ? RuleApplicationMode.fromValue(request.applicationMode())
                            : current.action().applicationMode();
            UUID suggestedCategoryId =
                    request.suggestedCategoryId() != null
                            ? request.suggestedCategoryId()
                            : current.action().suggestedCategoryId();
            UUID suggestedTargetAccountId =
                    request.suggestedTargetAccountId() != null
                            ? request.suggestedTargetAccountId()
                            : current.action().suggestedTargetAccountId();
            Short suggestedTargetProviderCode =
                    request.suggestedTargetProviderCode() != null
                            ? request.suggestedTargetProviderCode()
                            : current.action().suggestedTargetProviderCode();
            action =
                    new RuleAction(
                            kind,
                            suggestedCategoryId,
                            suggestedTargetAccountId,
                            suggestedTargetProviderCode,
                            mode);
        }

        BankImportRule updated =
                ruleService.updateRule(
                        principal.id(),
                        ruleId,
                        request.sourceAccountId(),
                        request.name(),
                        request.enabled(),
                        request.priority(),
                        condition,
                        action);
        return ResponseEntity.ok(toResponse(updated));
    }

    @PostMapping("/rules/{ruleId}/delete")
    public ResponseEntity<Void> deleteRule(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("ruleId") UUID ruleId) {
        ruleService.deleteRule(principal.id(), ruleId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/rule-templates")
    public ResponseEntity<List<BankImportRuleTemplateResponse>> listTemplates() {
        List<BankImportRuleTemplateResponse> templates =
                ruleService.listTemplates(MUFG_PROVIDER_CODE).stream()
                        .map(this::toTemplateResponse)
                        .toList();
        return ResponseEntity.ok(templates);
    }

    @PostMapping("/rule-templates/{templateKey}/enable")
    public ResponseEntity<BankImportRuleResponse> enableTemplate(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("templateKey") String templateKey) {
        BankImportRule created =
                ruleService.enableTemplate(principal.id(), MUFG_PROVIDER_CODE, templateKey);
        return ResponseEntity.ok(toResponse(created));
    }

    private BankImportRuleResponse toResponse(BankImportRule rule) {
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
