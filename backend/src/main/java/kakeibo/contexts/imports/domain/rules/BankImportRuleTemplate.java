package kakeibo.contexts.imports.domain.rules;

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
            "salary",
            (short) 101,
            "Salary Income",
            "Suggests income category when statement summary or details contains salary keywords.",
            new RuleCondition.Composite(
                RuleCondition.CompositeType.ANY,
                List.of(
                    new RuleCondition.Leaf("summary", "equalsAny", null, List.of("給料", "賞与")),
                    new RuleCondition.Leaf("details", "containsAny", null, List.of("給与", "ボーナス"))),
                null),
            new RuleAction(RuleActionKind.CATEGORY, null, null, null, RuleApplicationMode.AUTO),
            10),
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
            10),
        new BankImportRuleTemplate(
            "paidy",
            (short) 101,
            "Paidy Settlement",
            "Suggests transfer to Paidy account when statement details contain Paidy.",
            new RuleCondition.Leaf("details", "contains", "ペイディ", null),
            new RuleAction(
                RuleActionKind.TRANSFER_TARGET,
                null,
                null,
                (short) 301,
                RuleApplicationMode.SUGGEST),
            10));
  }
}
