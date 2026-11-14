package kakeibo.contexts.imports.application.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.application.rules.BankImportRuleService.RuleMatchResult;
import kakeibo.contexts.imports.domain.rules.BankImportRule;
import kakeibo.contexts.imports.domain.rules.BankImportRuleRepository;
import kakeibo.contexts.imports.domain.rules.RuleAction;
import kakeibo.contexts.imports.domain.rules.RuleActionKind;
import kakeibo.contexts.imports.domain.rules.RuleApplicationMode;
import kakeibo.contexts.imports.domain.rules.RuleCondition;
import kakeibo.sharedkernel.application.NotFoundException;
import org.junit.jupiter.api.Test;

class BankImportRuleServiceTest {

    private final BankImportRuleRepository rules = mock(BankImportRuleRepository.class);
    private final BankImportRuleService service = new BankImportRuleService(rules);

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
    void templatesDoNotExposeActionsWithoutRequiredTargets() {
        UUID userId = UUID.randomUUID();
        short mufg = 101;

        assertThatThrownBy(() -> service.enableTemplate(userId, mufg, "salary"))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("Template not found");
    }

    @Test
    void loadsApplicableRulesOnceAndEvaluatesInMemorySet() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short mufg = 101;
        UUID categoryId = UUID.randomUUID();

        BankImportRule rule =
                new BankImportRule(
                        UUID.randomUUID(),
                        userId,
                        mufg,
                        accountId,
                        "Interest",
                        true,
                        1,
                        new RuleCondition.Leaf("summary", "contains", "利息", null),
                        new RuleAction(
                                RuleActionKind.CATEGORY, categoryId, null, null, RuleApplicationMode.AUTO),
                        OffsetDateTime.now(),
                        OffsetDateTime.now());

        when(rules.findByUserIdAndProviderCode(userId, mufg)).thenReturn(List.of(rule));

        List<BankImportRule> applicable = service.loadApplicableRules(userId, mufg, accountId);
        assertThat(applicable).containsExactly(rule);

        RuleMatchResult match1 = service.matchRules(applicable, "利息入金", "");
        assertThat(match1.matchedRules()).hasSize(1);
        assertThat(match1.winningCategoryRule()).isEqualTo(rule);

        RuleMatchResult match2 = service.matchRules(applicable, "振込", "");
        assertThat(match2.matchedRules()).isEmpty();
        assertThat(match2.winningCategoryRule()).isNull();
    }
}
