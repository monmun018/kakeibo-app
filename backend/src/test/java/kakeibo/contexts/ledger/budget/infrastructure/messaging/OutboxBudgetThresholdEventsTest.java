package kakeibo.contexts.ledger.budget.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.budget.application.BudgetThresholdReachedV1;
import kakeibo.platform.messaging.outbox.OutboxEventEntity;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class OutboxBudgetThresholdEventsTest {
    private static final UUID EVENT_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static final UUID BUDGET_ID = UUID.fromString("00000000-0000-7000-8000-000000000003");
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-08-15T12:00:00Z");
    private static final String EXPECTED_EVENT_TYPE = "BudgetThresholdReached";
    private static final int EXPECTED_EVENT_VERSION = 1;
    private static final String EXPECTED_ROUTING_KEY = "budget.threshold.reached.v1";
    private static final String EXPECTED_PENDING_STATUS = "PENDING";

    private OutboxEventRepository repository;
    private ObjectMapper objectMapper;
    private OutboxBudgetThresholdEvents adapter;

    @BeforeEach
    void setUp() {
        repository = mock(OutboxEventRepository.class);
        objectMapper = new ObjectMapper();
        adapter = new OutboxBudgetThresholdEvents(repository, objectMapper);
    }

    @Test
    void appendSerializesBudgetThresholdReachedFact() {
        BudgetThresholdReachedV1 event =
                new BudgetThresholdReachedV1(EVENT_ID, USER_ID, BUDGET_ID, "2026-08", 80, NOW);

        adapter.append(event);

        ArgumentCaptor<OutboxEventEntity> captor = ArgumentCaptor.forClass(OutboxEventEntity.class);
        verify(repository).save(captor.capture());
        OutboxEventEntity entity = captor.getValue();

        assertThat(entity.getEventId()).isEqualTo(EVENT_ID);
        assertThat(entity.getEventType()).isEqualTo(EXPECTED_EVENT_TYPE);
        assertThat(entity.getEventVersion()).isEqualTo(EXPECTED_EVENT_VERSION);
        assertThat(entity.getRoutingKey()).isEqualTo(EXPECTED_ROUTING_KEY);
        assertThat(entity.getAggregateId()).isEqualTo(BUDGET_ID);
        assertThat(entity.getUserId()).isEqualTo(USER_ID);
        assertThat(entity.getStatus()).isEqualTo(EXPECTED_PENDING_STATUS);
        assertThat(entity.getRetryCount()).isZero();
        assertThat(entity.getCreatedAt()).isEqualTo(NOW);
        assertThat(entity.getUpdatedAt()).isEqualTo(NOW);
        assertThat(entity.getPayloadJson()).contains("\"threshold\":80");
        assertThat(entity.getPayloadJson()).contains("\"month\":\"2026-08\"");
    }
}
