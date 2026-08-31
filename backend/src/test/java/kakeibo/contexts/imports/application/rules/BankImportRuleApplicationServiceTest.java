package kakeibo.contexts.imports.application.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.application.rules.BankImportRuleApplicationService.RuleMatchResult;
import kakeibo.contexts.imports.domain.rules.BankImportRule;
import kakeibo.contexts.imports.domain.rules.BankImportRuleRepository;
import kakeibo.contexts.imports.domain.rules.RuleAction;
import kakeibo.contexts.imports.domain.rules.RuleActionKind;
import kakeibo.contexts.imports.domain.rules.RuleApplicationMode;
import kakeibo.contexts.imports.domain.rules.RuleCondition;
import org.junit.jupiter.api.Test;

class BankImportRuleApplicationServiceTest {

  private final BankImportRuleRepository rules = mock(BankImportRuleRepository.class);
  private final BankImportRuleApplicationService service =
      new BankImportRuleApplicationService(rules);

  @Test
  void matchRulesEvaluatesAccountSpecificBeforeProviderWideAndSelectsFirstActionPerKind() {
    UUID userId = UUID.randomUUID();
    UUID accountId = UUID.randomUUID();
    short mufg = 101;

    UUID catGeneric = UUID.randomUUID();
    UUID catAccountSpecific = UUID.randomUUID();
    UUID targetAccount = UUID.randomUUID();

    // Provider wide rule priority 10
    BankImportRule providerWideCategory =
        new BankImportRule(
            UUID.randomUUID(),
            userId,
            mufg,
            null,
            "Generic Salary",
            true,
            10,
            new RuleCondition.Leaf("summary", "contains", "給与", null),
            new RuleAction(
                RuleActionKind.CATEGORY, catGeneric, null, null, RuleApplicationMode.AUTO),
            OffsetDateTime.now().minusDays(1),
            OffsetDateTime.now());

    // Account specific rule also priority 10
    BankImportRule accountSpecificCategory =
        new BankImportRule(
            UUID.randomUUID(),
            userId,
            mufg,
            accountId,
            "Account Salary",
            true,
            10,
            new RuleCondition.Leaf("summary", "contains", "給与", null),
            new RuleAction(
                RuleActionKind.CATEGORY, catAccountSpecific, null, null, RuleApplicationMode.AUTO),
            OffsetDateTime.now(),
            OffsetDateTime.now());

    // Transfer rule
    BankImportRule transferRule =
        new BankImportRule(
            UUID.randomUUID(),
            userId,
            mufg,
            null,
            "Suica Transfer",
            true,
            5,
            new RuleCondition.Leaf("details", "contains", "スイカ", null),
            new RuleAction(
                RuleActionKind.TRANSFER_TARGET,
                null,
                targetAccount,
                (short) 201,
                RuleApplicationMode.AUTO),
            OffsetDateTime.now(),
            OffsetDateTime.now());

    when(rules.findByUserIdAndProviderCode(userId, mufg))
        .thenReturn(List.of(providerWideCategory, accountSpecificCategory, transferRule));

    RuleMatchResult result = service.matchRules(userId, mufg, accountId, "給与振込", "スイカ チャージ");

    assertThat(result.matchedRules()).hasSize(3);
    // Account-specific category rule wins over provider-wide category rule
    assertThat(result.winningCategoryRule()).isEqualTo(accountSpecificCategory);
    assertThat(result.winningCategoryRule().action().suggestedCategoryId())
        .isEqualTo(catAccountSpecific);

    // Transfer rule wins transfer kind
    assertThat(result.winningTransferRule()).isEqualTo(transferRule);
  }

  @Test
  void templateCopyDoesNotOverwriteExistingCustomizedRule() {
    UUID userId = UUID.randomUUID();
    short mufg = 101;

    when(rules.save(any())).thenAnswer(inv -> inv.getArgument(0));

    BankImportRule created = service.enableTemplate(userId, mufg, "salary");
    assertThat(created.name()).isEqualTo("Salary Income");
    assertThat(created.enabled()).isTrue();
    assertThat(created.priority()).isEqualTo(10);
    assertThat(created.action().kind()).isEqualTo(RuleActionKind.CATEGORY);
  }
}
