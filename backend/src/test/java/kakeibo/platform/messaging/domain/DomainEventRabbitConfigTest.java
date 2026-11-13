package kakeibo.platform.messaging.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.amqp.autoconfigure.RabbitProperties;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.test.util.ReflectionTestUtils;

class DomainEventRabbitConfigTest {

    private final DomainEventRabbitConfig config = new DomainEventRabbitConfig();
    private final DomainEventMessagingProperties properties = new DomainEventMessagingProperties();

    @Test
    void domainEventsExchange_isDurableTopicExchange() {
        TopicExchange exchange = config.domainEventsExchange(properties);

        assertThat(exchange.getName()).isEqualTo("kakeibo.domain-events");
        assertThat(exchange.isDurable()).isTrue();
        assertThat(exchange.isAutoDelete()).isFalse();
    }

    @Test
    void domainEventsDeadLetterExchange_isDurableTopicExchange() {
        TopicExchange exchange = config.domainEventsDeadLetterExchange(properties);

        assertThat(exchange.getName()).isEqualTo("kakeibo.domain-events.dlx");
        assertThat(exchange.isDurable()).isTrue();
        assertThat(exchange.isAutoDelete()).isFalse();
    }

    @Test
    void notificationAndBudgetQueues_routeToDeadLetterExchange() {
        Queue notificationQueue = config.domainEventsNotificationQueue(properties);
        Queue budgetQueue = config.domainEventsBudgetQueue(properties);
        Queue dlq = config.domainEventsDeadLetterQueue(properties);

        assertThat(notificationQueue.getName()).isEqualTo("kakeibo.notifications.projection");
        assertThat(notificationQueue.isDurable()).isTrue();
        assertThat(notificationQueue.getArguments())
                .containsEntry("x-dead-letter-exchange", "kakeibo.domain-events.dlx");

        assertThat(budgetQueue.getName()).isEqualTo("kakeibo.budget.transaction-events");
        assertThat(budgetQueue.isDurable()).isTrue();
        assertThat(budgetQueue.getArguments())
                .containsEntry("x-dead-letter-exchange", "kakeibo.domain-events.dlx");

        assertThat(dlq.getName()).isEqualTo("kakeibo.domain-events.dlq");
        assertThat(dlq.isDurable()).isTrue();
    }

    @Test
    void bindings_matchApprovedRoutingPatterns() {
        TopicExchange exchange = config.domainEventsExchange(properties);
        TopicExchange dlx = config.domainEventsDeadLetterExchange(properties);
        Queue notificationQueue = config.domainEventsNotificationQueue(properties);
        Queue budgetQueue = config.domainEventsBudgetQueue(properties);
        Queue dlq = config.domainEventsDeadLetterQueue(properties);

        Binding budgetBinding = config.domainEventsBudgetBinding(exchange, budgetQueue);
        Binding receiptBinding =
                config.domainEventsNotificationReceiptBinding(exchange, notificationQueue);
        Binding mailBinding = config.domainEventsNotificationMailBinding(exchange, notificationQueue);
        Binding exportBinding =
                config.domainEventsNotificationExportBinding(exchange, notificationQueue);
        Binding thresholdBinding =
                config.domainEventsNotificationBudgetBinding(exchange, notificationQueue);
        Binding dlqBinding = config.domainEventsDeadLetterBinding(dlx, dlq);

        assertThat(budgetBinding.getRoutingKey()).isEqualTo("ledger.budget-impact.#");
        assertThat(receiptBinding.getRoutingKey()).isEqualTo("receipt.review.#");
        assertThat(mailBinding.getRoutingKey()).isEqualTo("mail.candidate.#");
        assertThat(exportBinding.getRoutingKey()).isEqualTo("export.job.#");
        assertThat(thresholdBinding.getRoutingKey()).isEqualTo("budget.threshold.#");
        assertThat(dlqBinding.getRoutingKey()).isEqualTo("#");
    }

    @Test
    void listenerContainerFactory_disablesDefaultRequeueRejected() {
        SimpleRabbitListenerContainerFactoryConfigurer configurer =
                new SimpleRabbitListenerContainerFactoryConfigurer(new RabbitProperties());
        ConnectionFactory connectionFactory = mock(ConnectionFactory.class);

        SimpleRabbitListenerContainerFactory factory =
                config.domainEventsRabbitListenerContainerFactory(configurer, connectionFactory);

        assertThat(ReflectionTestUtils.getField(factory, "defaultRequeueRejected")).isEqualTo(false);
    }
}
