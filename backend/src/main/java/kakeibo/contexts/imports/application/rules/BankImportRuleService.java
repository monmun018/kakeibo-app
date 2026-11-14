package kakeibo.contexts.imports.application.rules;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.domain.rules.BankImportRule;
import kakeibo.contexts.imports.domain.rules.BankImportRuleRepository;
import kakeibo.contexts.imports.domain.rules.BankImportRuleTemplate;
import kakeibo.contexts.imports.domain.rules.RuleAction;
import kakeibo.contexts.imports.domain.rules.RuleActionKind;
import kakeibo.contexts.imports.domain.rules.RuleCondition;
import kakeibo.contexts.imports.domain.rules.RuleConditionEvaluator;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BankImportRuleService {

    private final BankImportRuleRepository rules;
    private final RuleConditionEvaluator evaluator = new RuleConditionEvaluator();

    public BankImportRuleService(BankImportRuleRepository rules) {
        this.rules = rules;
    }

    @Transactional(readOnly = true)
    public List<BankImportRule> listRules(UUID userId, short providerCode) {
        return rules.findByUserIdAndProviderCode(userId, providerCode);
    }

    @Transactional(readOnly = true)
    public BankImportRule getRule(UUID userId, UUID ruleId) {
        return rules
                .findByIdAndUserId(ruleId, userId)
                .orElseThrow(() -> new NotFoundException("Rule not found"));
    }

    @Transactional
    public BankImportRule createRule(
            UUID userId,
            short providerCode,
            UUID sourceAccountId,
            String name,
            boolean enabled,
            int priority,
            RuleCondition condition,
            RuleAction action) {
        evaluator.validate(condition);
        OffsetDateTime now = OffsetDateTime.now();
        BankImportRule rule =
                new BankImportRule(
                        null,
                        userId,
                        providerCode,
                        sourceAccountId,
                        name,
                        enabled,
                        priority,
                        condition,
                        action,
                        now,
                        now);
        return rules.save(rule);
    }

    @Transactional
    public BankImportRule updateRule(
            UUID userId,
            UUID ruleId,
            UUID sourceAccountId,
            String name,
            Boolean enabled,
            Integer priority,
            RuleCondition condition,
            RuleAction action) {
        BankImportRule current = getRule(userId, ruleId);
        if (condition != null) {
            evaluator.validate(condition);
        }
        OffsetDateTime now = OffsetDateTime.now();
        BankImportRule updated =
                new BankImportRule(
                        current.id(),
                        userId,
                        current.providerCode(),
                        sourceAccountId != null ? sourceAccountId : current.sourceAccountId(),
                        name != null ? name : current.name(),
                        enabled != null ? enabled : current.enabled(),
                        priority != null ? priority : current.priority(),
                        condition != null ? condition : current.condition(),
                        action != null ? action : current.action(),
                        current.createdAt(),
                        now);
        return rules.save(updated);
    }

    @Transactional
    public void deleteRule(UUID userId, UUID ruleId) {
        rules.delete(ruleId, userId);
    }

    @Transactional(readOnly = true)
    public List<BankImportRuleTemplate> listTemplates(short providerCode) {
        if (providerCode == 101) {
            return BankImportRuleTemplate.getMufgTemplates();
        }
        return List.of();
    }

    @Transactional
    public BankImportRule enableTemplate(UUID userId, short providerCode, String templateKey) {
        List<BankImportRuleTemplate> templates = listTemplates(providerCode);
        BankImportRuleTemplate template =
                templates.stream()
                        .filter(t -> t.key().equalsIgnoreCase(templateKey))
                        .findFirst()
                        .orElseThrow(() -> new NotFoundException("Template not found: " + templateKey));

        return createRule(
                userId,
                providerCode,
                null,
                template.name(),
                true,
                template.priority(),
                template.condition(),
                template.action());
    }

    /**
     * Loads and sorts all enabled rules applicable to the given user, provider, and account.
     * Account-specific rules are prioritized before provider-wide rules, followed by descending
     * priority and ascending creation time.
     */
    @Transactional(readOnly = true)
    public List<BankImportRule> loadApplicableRules(
            UUID userId, short providerCode, UUID sourceAccountId) {
        List<BankImportRule> allRules = rules.findByUserIdAndProviderCode(userId, providerCode);

        return allRules.stream()
                .filter(BankImportRule::enabled)
                .filter(
                        r ->
                                r.sourceAccountId() == null
                                        || (sourceAccountId != null && r.sourceAccountId().equals(sourceAccountId)))
                .sorted(
                        Comparator.comparing((BankImportRule r) -> r.sourceAccountId() != null ? 0 : 1)
                                .thenComparing(Comparator.comparingInt(BankImportRule::priority).reversed())
                                .thenComparing(BankImportRule::createdAt))
                .toList();
    }

    /**
     * Evaluates an in-memory set of applicable rules against the raw transaction summary and details.
     */
    public RuleMatchResult matchRules(
            List<BankImportRule> applicableRules, String rawSummary, String rawDetails) {
        if (applicableRules == null || applicableRules.isEmpty()) {
            return new RuleMatchResult(List.of(), null, null);
        }

        List<BankImportRule> matchedRules = new ArrayList<>();
        BankImportRule winningCategoryRule = null;
        BankImportRule winningTransferRule = null;

        for (BankImportRule rule : applicableRules) {
            if (evaluator.evaluate(rule.condition(), rawSummary, rawDetails)) {
                matchedRules.add(rule);
                if (rule.action().kind() == RuleActionKind.CATEGORY && winningCategoryRule == null) {
                    winningCategoryRule = rule;
                } else if (rule.action().kind() == RuleActionKind.TRANSFER_TARGET
                        && winningTransferRule == null) {
                    winningTransferRule = rule;
                }
            }
        }

        return new RuleMatchResult(matchedRules, winningCategoryRule, winningTransferRule);
    }

    /**
     * Matches candidate rules against the given summary and details, sorting by account-precedence
     * and priority.
     */
    @Transactional(readOnly = true)
    public RuleMatchResult matchRules(
            UUID userId, short providerCode, UUID sourceAccountId, String rawSummary, String rawDetails) {
        List<BankImportRule> applicable = loadApplicableRules(userId, providerCode, sourceAccountId);
        return matchRules(applicable, rawSummary, rawDetails);
    }

    public record RuleMatchResult(
            List<BankImportRule> matchedRules,
            BankImportRule winningCategoryRule,
            BankImportRule winningTransferRule) {}
}
