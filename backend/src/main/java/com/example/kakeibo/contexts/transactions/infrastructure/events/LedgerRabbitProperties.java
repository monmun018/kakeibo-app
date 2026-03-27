package com.example.kakeibo.contexts.transactions.infrastructure.events;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.ledger.events")
public record LedgerRabbitProperties(
        String exchange,
        String transactionsQueue,
        String balancesQueue,
        long outboxPollMs,
        int maxRetries) {
}
