package kakeibo.contexts.imports.domain.rules;

import java.util.UUID;

/** Describes the action payload associated with a bank import rule. */
public record RuleAction(
        RuleActionKind kind,
        UUID suggestedCategoryId,
        UUID suggestedTargetAccountId,
        Short suggestedTargetProviderCode,
        RuleApplicationMode applicationMode) {

    public RuleAction {
        if (kind == null) {
            throw new IllegalArgumentException("RULE_REFERENCE_INVALID: Rule action kind is required");
        }
        if (applicationMode == null) {
            throw new IllegalArgumentException(
                    "RULE_REFERENCE_INVALID: Rule application mode is required");
        }
    }
}
