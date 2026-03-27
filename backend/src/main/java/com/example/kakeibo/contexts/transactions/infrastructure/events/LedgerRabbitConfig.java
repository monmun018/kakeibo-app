package com.example.kakeibo.contexts.transactions.infrastructure.events;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@Configuration
@EnableConfigurationProperties(LedgerRabbitProperties.class)
public class LedgerRabbitConfig {

    @Bean
    TopicExchange ledgerEventsExchange(LedgerRabbitProperties properties) {
        return new TopicExchange(properties.exchange(), true, false);
    }

    @Bean
    Queue ledgerTransactionsProjectionQueue(LedgerRabbitProperties properties) {
        return new Queue(properties.transactionsQueue(), true);
    }

    @Bean
    Queue ledgerBalancesProjectionQueue(LedgerRabbitProperties properties) {
        return new Queue(properties.balancesQueue(), true);
    }

    @Bean
    Binding ledgerTransactionsBinding(
            TopicExchange ledgerEventsExchange,
            Queue ledgerTransactionsProjectionQueue) {
        return BindingBuilder.bind(ledgerTransactionsProjectionQueue)
                .to(ledgerEventsExchange)
                .with("ledger.#");
    }

    @Bean
    Binding ledgerBalancesBinding(
            TopicExchange ledgerEventsExchange,
            Queue ledgerBalancesProjectionQueue) {
        return BindingBuilder.bind(ledgerBalancesProjectionQueue)
                .to(ledgerEventsExchange)
                .with("ledger.#");
    }
}
