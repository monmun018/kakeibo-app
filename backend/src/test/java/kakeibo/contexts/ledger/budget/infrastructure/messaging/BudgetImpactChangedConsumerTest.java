package kakeibo.contexts.ledger.budget.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.application.BudgetThresholdEvaluator;
import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class BudgetImpactChangedConsumerTest {
    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID CATEGORY_1 = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static final UUID CATEGORY_2 = UUID.fromString("00000000-0000-7000-8000-000000000003");
    private static final UUID TXN_ID = UUID.fromString("00000000-0000-7000-8000-000000000004");
    private static final UUID EVENT_ID = UUID.fromString("00000000-0000-7000-8000-000000000005");
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-08-15T12:00:00Z");

    private BudgetThresholdEvaluator evaluator;
    private ObjectMapper objectMapper;
    private BudgetImpactChangedConsumer consumer;

    @BeforeEach
    void setUp() {
        evaluator = mock(BudgetThresholdEvaluator.class);
        objectMapper = new ObjectMapper();
        consumer = new BudgetImpactChangedConsumer(objectMapper, evaluator);
    }

    @Test
    void onMessageParsesEventAndEvaluatesUniquePeriods() {
        TransactionBudgetImpactChangedV1 event =
                new TransactionBudgetImpactChangedV1(
                        EVENT_ID,
                        TXN_ID,
                        USER_ID,
                        List.of(
                                new AffectedBudgetPeriodV1(CATEGORY_1, "2026-08"),
                                new AffectedBudgetPeriodV1(CATEGORY_2, "2026-09"),
                                new AffectedBudgetPeriodV1(CATEGORY_1, "2026-08")), // duplicate
                        NOW);
        String payload = objectMapper.writeValueAsString(event);

        consumer.onMessage(payload);

        verify(evaluator).evaluate(USER_ID, CATEGORY_1, YearMonth.of(2026, 8), NOW);
        verify(evaluator).evaluate(USER_ID, CATEGORY_2, YearMonth.of(2026, 9), NOW);
        verify(evaluator, times(2)).evaluate(any(), any(), any(), any());
    }

    @Test
    void onMessageRejectsInvalidMonthFormat() {
        String payload =
                """
        {
          "eventId": "%s",
          "transactionId": "%s",
          "userId": "%s",
          "affectedPeriods": [{"categoryId": "%s", "month": "2026-8"}],
          "occurredAt": "%s"
        }
                """
                        .formatted(EVENT_ID, TXN_ID, USER_ID, CATEGORY_1, NOW);

        assertThatThrownBy(() -> consumer.onMessage(payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid budget period month format");

        verify(evaluator, never()).evaluate(any(), any(), any(), any());
    }

    @Test
    void onMessageRejectsInvalidMonth13() {
        String payload =
                """
        {
          "eventId": "%s",
          "transactionId": "%s",
          "userId": "%s",
          "affectedPeriods": [{"categoryId": "%s", "month": "2026-13"}],
          "occurredAt": "%s"
        }
                """
                        .formatted(EVENT_ID, TXN_ID, USER_ID, CATEGORY_1, NOW);

        assertThatThrownBy(() -> consumer.onMessage(payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid budget period month format");

        verify(evaluator, never()).evaluate(any(), any(), any(), any());
    }

    @Test
    void onMessageRejectsNullCategoryId() {
        String payload =
                """
        {
          "eventId": "%s",
          "transactionId": "%s",
          "userId": "%s",
          "affectedPeriods": [{"categoryId": null, "month": "2026-08"}],
          "occurredAt": "%s"
        }
                """
                        .formatted(EVENT_ID, TXN_ID, USER_ID, NOW);

        assertThatThrownBy(() -> consumer.onMessage(payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Category ID must not be null");

        verify(evaluator, never()).evaluate(any(), any(), any(), any());
    }

    @Test
    void onMessageRejectsMalformedJson() {
        assertThatThrownBy(() -> consumer.onMessage("not json"))
                .isInstanceOf(IllegalArgumentException.class);

        verify(evaluator, never()).evaluate(any(), any(), any(), any());
    }

    @Test
    void onMessageRejectsNullUserId() {
        String payload =
                """
        {
          "eventId": "%s",
          "transactionId": "%s",
          "userId": null,
          "affectedPeriods": [{"categoryId": "%s", "month": "2026-08"}],
          "occurredAt": "%s"
        }
                """
                        .formatted(EVENT_ID, TXN_ID, CATEGORY_1, NOW);

        assertThatThrownBy(() -> consumer.onMessage(payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("User ID must not be null");

        verify(evaluator, never()).evaluate(any(), any(), any(), any());
    }
}
