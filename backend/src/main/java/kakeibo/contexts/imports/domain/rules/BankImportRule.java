package kakeibo.contexts.imports.domain.rules;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Represents a user-configured bank statement import rule. */
public record BankImportRule(
        UUID id,
        UUID userId,
        short providerCode,
        UUID sourceAccountId,
        String name,
        boolean enabled,
        int priority,
        RuleCondition condition,
        RuleAction action,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    public BankImportRule {
        if (userId == null) {
            throw new IllegalArgumentException("RULE_REFERENCE_INVALID: User id is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("RULE_REFERENCE_INVALID: Rule name is required");
        }
        if (condition == null) {
            throw new IllegalArgumentException("RULE_CONDITION_INVALID: Condition is required");
        }
        if (action == null) {
            throw new IllegalArgumentException("RULE_REFERENCE_INVALID: Action is required");
        }
    }
}
