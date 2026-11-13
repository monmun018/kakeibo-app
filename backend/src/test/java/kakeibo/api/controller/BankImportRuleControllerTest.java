package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.imports.BankImportRuleDtos.BankImportRuleResponse;
import kakeibo.api.contract.imports.BankImportRuleDtos.BankImportRuleTemplateResponse;
import kakeibo.api.contract.imports.BankImportRuleDtos.CreateRuleRequest;
import kakeibo.api.contract.imports.BankImportRuleDtos.UpdateRuleRequest;
import kakeibo.contexts.imports.application.rules.BankImportRuleService;
import kakeibo.contexts.imports.domain.rules.BankImportRule;
import kakeibo.contexts.imports.domain.rules.BankImportRuleTemplate;
import kakeibo.contexts.imports.domain.rules.RuleAction;
import kakeibo.contexts.imports.domain.rules.RuleActionKind;
import kakeibo.contexts.imports.domain.rules.RuleApplicationMode;
import kakeibo.contexts.imports.domain.rules.RuleCondition;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class BankImportRuleControllerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final short MUFG_PROVIDER_CODE = 101;

    private final BankImportRuleService ruleService = mock(BankImportRuleService.class);
    private final BankImportRuleController controller = new BankImportRuleController(ruleService);

    private final UUID userId = UUID.randomUUID();
    private final UUID ruleId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final UserPrincipal principal =
            new UserPrincipal(userId, "user@example.com", "ROLE_USER");

    @Test
    void createRuleDeserializesConditionAndReturnsResponse() throws Exception {
        JsonNode conditionNode =
                MAPPER.readTree(
                        "{\"field\":\"counterparty\",\"operator\":\"CONTAINS\",\"value\":\"Amazon\"}");
        CreateRuleRequest request =
                new CreateRuleRequest(
                        "Amazon Shopping",
                        accountId,
                        true,
                        10,
                        conditionNode,
                        "CATEGORY",
                        UUID.randomUUID(),
                        null,
                        null,
                        "SUGGEST");

        RuleCondition domainCondition =
                new RuleCondition.Leaf("counterparty", "CONTAINS", "Amazon", null);
        RuleAction domainAction =
                new RuleAction(
                        RuleActionKind.CATEGORY,
                        request.suggestedCategoryId(),
                        null,
                        null,
                        RuleApplicationMode.SUGGEST);

        BankImportRule createdRule =
                new BankImportRule(
                        ruleId,
                        userId,
                        MUFG_PROVIDER_CODE,
                        accountId,
                        "Amazon Shopping",
                        true,
                        10,
                        domainCondition,
                        domainAction,
                        OffsetDateTime.now(),
                        OffsetDateTime.now());

        when(ruleService.createRule(
                        eq(userId),
                        eq(MUFG_PROVIDER_CODE),
                        eq(accountId),
                        eq("Amazon Shopping"),
                        eq(true),
                        eq(10),
                        any(RuleCondition.class),
                        any(RuleAction.class)))
                .thenReturn(createdRule);

        ResponseEntity<BankImportRuleResponse> response = controller.createRule(principal, request);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().name()).isEqualTo("Amazon Shopping");
        assertThat(response.getBody().condition().get("field").asText()).isEqualTo("counterparty");
        assertThat(response.getBody().condition().get("operator").asText()).isEqualTo("CONTAINS");
    }

    @Test
    void listRulesReturnsMappedResponses() {
        RuleCondition domainCondition = new RuleCondition.Leaf("summary", "EQUALS", "SALARY", null);
        RuleAction domainAction =
                new RuleAction(
                        RuleActionKind.CATEGORY, UUID.randomUUID(), null, null, RuleApplicationMode.AUTO);

        BankImportRule rule =
                new BankImportRule(
                        ruleId,
                        userId,
                        MUFG_PROVIDER_CODE,
                        null,
                        "Salary Rule",
                        true,
                        0,
                        domainCondition,
                        domainAction,
                        OffsetDateTime.now(),
                        OffsetDateTime.now());

        when(ruleService.listRules(userId, MUFG_PROVIDER_CODE)).thenReturn(List.of(rule));

        ResponseEntity<List<BankImportRuleResponse>> response = controller.listRules(principal);

        assertThat(response.getBody()).hasSize(1);
        assertThat(response.getBody().get(0).name()).isEqualTo("Salary Rule");
        assertThat(response.getBody().get(0).condition().get("field").asText()).isEqualTo("summary");
    }

    @Test
    void updateRuleParsesConditionAndReturnsUpdated() throws Exception {
        JsonNode conditionNode =
                MAPPER.readTree("{\"field\":\"amount\",\"operator\":\"GREATER_THAN\",\"value\":\"5000\"}");
        UpdateRuleRequest request =
                new UpdateRuleRequest(
                        "Large expense",
                        null,
                        true,
                        5,
                        conditionNode,
                        "CATEGORY",
                        UUID.randomUUID(),
                        null,
                        null,
                        "AUTO");

        BankImportRule currentRule =
                new BankImportRule(
                        ruleId,
                        userId,
                        MUFG_PROVIDER_CODE,
                        null,
                        "Old name",
                        false,
                        0,
                        new RuleCondition.Leaf("amount", "EQUALS", "1000", null),
                        new RuleAction(RuleActionKind.CATEGORY, null, null, null, RuleApplicationMode.SUGGEST),
                        OffsetDateTime.now(),
                        OffsetDateTime.now());

        BankImportRule updatedRule =
                new BankImportRule(
                        ruleId,
                        userId,
                        MUFG_PROVIDER_CODE,
                        null,
                        "Large expense",
                        true,
                        5,
                        new RuleCondition.Leaf("amount", "GREATER_THAN", "5000", null),
                        new RuleAction(
                                RuleActionKind.CATEGORY,
                                request.suggestedCategoryId(),
                                null,
                                null,
                                RuleApplicationMode.AUTO),
                        OffsetDateTime.now(),
                        OffsetDateTime.now());

        when(ruleService.getRule(userId, ruleId)).thenReturn(currentRule);
        when(ruleService.updateRule(
                        eq(userId),
                        eq(ruleId),
                        eq(null),
                        eq("Large expense"),
                        eq(true),
                        eq(5),
                        any(RuleCondition.class),
                        any(RuleAction.class)))
                .thenReturn(updatedRule);

        ResponseEntity<BankImportRuleResponse> response =
                controller.updateRule(principal, ruleId, request);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().name()).isEqualTo("Large expense");
        assertThat(response.getBody().condition().get("operator").asText()).isEqualTo("GREATER_THAN");
    }

    @Test
    void listTemplatesReturnsTemplateResponses() {
        RuleCondition condition = new RuleCondition.Leaf("counterparty", "CONTAINS", "Interest", null);
        BankImportRuleTemplate template =
                new BankImportRuleTemplate(
                        "interest",
                        MUFG_PROVIDER_CODE,
                        "Interest",
                        "Auto-categorize interest",
                        condition,
                        new RuleAction(RuleActionKind.CATEGORY, null, null, null, RuleApplicationMode.SUGGEST),
                        0);

        when(ruleService.listTemplates(MUFG_PROVIDER_CODE)).thenReturn(List.of(template));

        ResponseEntity<List<BankImportRuleTemplateResponse>> response = controller.listTemplates();

        assertThat(response.getBody()).hasSize(1);
        assertThat(response.getBody().get(0).key()).isEqualTo("interest");
        assertThat(response.getBody().get(0).condition().get("field").asText())
                .isEqualTo("counterparty");
    }

    @Test
    void deleteRuleDelegatesToService() {
        ResponseEntity<Void> response = controller.deleteRule(principal, ruleId);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        verify(ruleService).deleteRule(userId, ruleId);
    }
}
