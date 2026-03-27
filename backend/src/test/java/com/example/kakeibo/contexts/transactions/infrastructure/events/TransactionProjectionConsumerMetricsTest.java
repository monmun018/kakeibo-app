package com.example.kakeibo.contexts.transactions.infrastructure.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.transactions.domain.LedgerDomainEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TransactionProjectionConsumerMetricsTest {

    @Mock
    private ProjectionCheckpointService checkpointService;
    @Mock
    private LedgerProjectionService projectionService;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void recordsDuplicateResultWhenCheckpointAlreadyExists() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        TransactionProjectionConsumer consumer = new TransactionProjectionConsumer(
                objectMapper,
                checkpointService,
                projectionService,
                registry);
        LedgerDomainEvent event = event();
        when(checkpointService.markIfNotProcessed(event.eventId(), "transaction-read-model")).thenReturn(false);

        consumer.onMessage(objectMapper.writeValueAsString(event));

        verify(projectionService, never()).rebuildTransactionProjection(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertThat(registry.get("kakeibo_projection_consume_total")
                .tag("consumer", "transaction-read-model")
                .tag("result", "duplicate")
                .counter()
                .count()).isEqualTo(1.0);
    }

    @Test
    void recordsFailedResultWhenPayloadIsInvalid() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        TransactionProjectionConsumer consumer = new TransactionProjectionConsumer(
                objectMapper,
                checkpointService,
                projectionService,
                registry);

        assertThatThrownBy(() -> consumer.onMessage("invalid-json"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid ledger event payload");

        assertThat(registry.get("kakeibo_projection_consume_total")
                .tag("consumer", "transaction-read-model")
                .tag("result", "failed")
                .counter()
                .count()).isEqualTo(1.0);
    }

    private LedgerDomainEvent event() {
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        return new LedgerDomainEvent(
                eventId,
                "ledger.entry.recorded",
                "ledger.recorded",
                userId,
                UUID.randomUUID(),
                OffsetDateTime.now(),
                Map.of("affectedAccountIds", List.of(accountId.toString())));
    }
}
