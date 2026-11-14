package kakeibo.contexts.imports.rules.domain;

import java.util.List;

/** Defines built-in rule templates that users can enable. */
public record BankImportRuleTemplate(
        String key,
        short providerCode,
        String name,
        String description,
        RuleCondition condition,
        RuleAction action,
        int priority) {

    public static List<BankImportRuleTemplate> getMufgTemplates() {
        return List.of(
                new BankImportRuleTemplate(
                        "suica",
                        (short) 101,
                        "Suica Transfer",
                        "Suggests transfer to Suica e-wallet when statement details contain Suica.",
                        new RuleCondition.Leaf("details", "contains", "スイカ", null),
                        new RuleAction(
                                RuleActionKind.TRANSFER_TARGET, null, null, (short) 201, RuleApplicationMode.AUTO),
                        10),
                new BankImportRuleTemplate(
                        "paypay",
                        (short) 101,
                        "PayPay Transfer",
                        "Suggests transfer to PayPay e-wallet when statement details contain PayPay.",
                        new RuleCondition.Leaf("details", "contains", "ペイペイ", null),
                        new RuleAction(
                                RuleActionKind.TRANSFER_TARGET, null, null, (short) 202, RuleApplicationMode.AUTO),
                        10));
    }
}
