package com.example.kakeibo.contexts.transactions.infrastructure.events;

import com.example.kakeibo.contexts.transactions.domain.LedgerDomainEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class TransactionProjectionConsumer {

    private static final String CONSUMER = "transaction-read-model";

    private final ObjectMapper objectMapper;
    private final ProjectionCheckpointService checkpointService;
    private final LedgerProjectionService projectionService;
    private final Counter processedCounter;
    private final Counter duplicateCounter;
    private final Counter failedCounter;

    public TransactionProjectionConsumer(
            ObjectMapper objectMapper,
            ProjectionCheckpointService checkpointService,
            LedgerProjectionService projectionService,
            MeterRegistry meterRegistry) {
        this.objectMapper = objectMapper;
        this.checkpointService = checkpointService;
        this.projectionService = projectionService;
        this.processedCounter = Counter.builder("kakeibo_projection_consume_total")
                .tag("consumer", CONSUMER)
                .tag("result", "processed")
                .register(meterRegistry);
        this.duplicateCounter = Counter.builder("kakeibo_projection_consume_total")
                .tag("consumer", CONSUMER)
                .tag("result", "duplicate")
                .register(meterRegistry);
        this.failedCounter = Counter.builder("kakeibo_projection_consume_total")
                .tag("consumer", CONSUMER)
                .tag("result", "failed")
                .register(meterRegistry);
    }

    @RabbitListener(queues = "${app.ledger.events.transactions-queue:kakeibo.ledger.projection.transactions}")
    @Transactional
    public void onMessage(String payloadJson) {
        try {
            LedgerDomainEvent event = parse(payloadJson);
            if (!checkpointService.markIfNotProcessed(event.eventId(), CONSUMER)) {
                duplicateCounter.increment();
                return;
            }
            for (UUID accountId : affectedAccountIds(event.payload())) {
                projectionService.rebuildTransactionProjection(event.userId(), accountId);
            }
            processedCounter.increment();
        } catch (RuntimeException ex) {
            failedCounter.increment();
            throw ex;
        }
    }

    private LedgerDomainEvent parse(String payloadJson) {
        try {
            return objectMapper.readValue(payloadJson, LedgerDomainEvent.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid ledger event payload");
        }
    }

    @SuppressWarnings("unchecked")
    private List<UUID> affectedAccountIds(Map<String, Object> payload) {
        Object raw = payload.get("affectedAccountIds");
        if (!(raw instanceof List<?> values)) {
            return List.of();
        }
        return values.stream().map(String::valueOf).map(UUID::fromString).toList();
    }
}
