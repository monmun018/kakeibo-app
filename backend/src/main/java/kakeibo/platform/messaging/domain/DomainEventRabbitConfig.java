package kakeibo.platform.messaging.domain;

import java.util.Map;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Declares the shared durable domain-event delivery topology, DLX routing, and listener policy.
 *
 * <p>Sets up the central {@code kakeibo.domain-events} topic exchange and binds:
 *
 * <ul>
 *   <li>The Budget transaction events queue to {@code ledger.budget-impact.#}
 *   <li>The Notifications projection queue to {@code receipt.review.#}, {@code mail.candidate.#},
 *       {@code export.job.#}, and {@code budget.threshold.#}
 *   <li>The dead-letter queue to the domain-events DLX with catch-all routing {@code #}
 * </ul>
 */
@Configuration
public class DomainEventRabbitConfig {

    /**
     * Declares the main durable topic exchange for shared domain events.
     *
     * @param properties messaging configuration properties
     * @return durable topic exchange
     */
    @Bean
    TopicExchange domainEventsExchange(DomainEventMessagingProperties properties) {
        return new TopicExchange(properties.getExchange(), true, false);
    }

    /**
     * Declares the dead-letter topic exchange for unprocessable domain events.
     *
     * @param properties messaging configuration properties
     * @return durable dead-letter topic exchange
     */
    @Bean
    TopicExchange domainEventsDeadLetterExchange(DomainEventMessagingProperties properties) {
        return new TopicExchange(properties.getDeadLetterExchange(), true, false);
    }

    /**
     * Declares the durable queue for notification projection event ingestion.
     *
     * @param properties messaging configuration properties
     * @return durable queue with DLX argument configured
     */
    @Bean
    Queue domainEventsNotificationQueue(DomainEventMessagingProperties properties) {
        return queue(properties.getNotificationQueue(), properties);
    }

    /**
     * Declares the durable queue for budget impact transaction event ingestion.
     *
     * @param properties messaging configuration properties
     * @return durable queue with DLX argument configured
     */
    @Bean
    Queue domainEventsBudgetQueue(DomainEventMessagingProperties properties) {
        return queue(properties.getBudgetQueue(), properties);
    }

    /**
     * Declares the durable dead-letter queue for unroutable or rejected domain events.
     *
     * @param properties messaging configuration properties
     * @return durable dead-letter queue
     */
    @Bean
    Queue domainEventsDeadLetterQueue(DomainEventMessagingProperties properties) {
        return new Queue(properties.getDeadLetterQueue(), true);
    }

    /**
     * Binds the budget queue to ledger budget-impact domain facts.
     *
     * @param domainEventsExchange main domain exchange
     * @param domainEventsBudgetQueue budget queue
     * @return binding for ledger budget impact events
     */
    @Bean
    Binding domainEventsBudgetBinding(
            TopicExchange domainEventsExchange, Queue domainEventsBudgetQueue) {
        return BindingBuilder.bind(domainEventsBudgetQueue)
                .to(domainEventsExchange)
                .with("ledger.budget-impact.#");
    }

    /**
     * Binds the notifications queue to receipt review ready domain facts.
     *
     * @param domainEventsExchange main domain exchange
     * @param domainEventsNotificationQueue notifications projection queue
     * @return binding for receipt review events
     */
    @Bean
    Binding domainEventsNotificationReceiptBinding(
            TopicExchange domainEventsExchange, Queue domainEventsNotificationQueue) {
        return BindingBuilder.bind(domainEventsNotificationQueue)
                .to(domainEventsExchange)
                .with("receipt.review.#");
    }

    /**
     * Binds the notifications queue to mail import candidate domain facts.
     *
     * @param domainEventsExchange main domain exchange
     * @param domainEventsNotificationQueue notifications projection queue
     * @return binding for mail candidate events
     */
    @Bean
    Binding domainEventsNotificationMailBinding(
            TopicExchange domainEventsExchange, Queue domainEventsNotificationQueue) {
        return BindingBuilder.bind(domainEventsNotificationQueue)
                .to(domainEventsExchange)
                .with("mail.candidate.#");
    }

    /**
     * Binds the notifications queue to export job completion/failure domain facts.
     *
     * @param domainEventsExchange main domain exchange
     * @param domainEventsNotificationQueue notifications projection queue
     * @return binding for export job events
     */
    @Bean
    Binding domainEventsNotificationExportBinding(
            TopicExchange domainEventsExchange, Queue domainEventsNotificationQueue) {
        return BindingBuilder.bind(domainEventsNotificationQueue)
                .to(domainEventsExchange)
                .with("export.job.#");
    }

    /**
     * Binds the notifications queue to budget threshold reached domain facts.
     *
     * @param domainEventsExchange main domain exchange
     * @param domainEventsNotificationQueue notifications projection queue
     * @return binding for budget threshold events
     */
    @Bean
    Binding domainEventsNotificationBudgetBinding(
            TopicExchange domainEventsExchange, Queue domainEventsNotificationQueue) {
        return BindingBuilder.bind(domainEventsNotificationQueue)
                .to(domainEventsExchange)
                .with("budget.threshold.#");
    }

    /**
     * Binds the domain events dead-letter queue to the dead-letter exchange with catch-all routing.
     *
     * @param domainEventsDeadLetterExchange dead-letter exchange
     * @param domainEventsDeadLetterQueue dead-letter queue
     * @return catch-all dead-letter binding
     */
    @Bean
    Binding domainEventsDeadLetterBinding(
            TopicExchange domainEventsDeadLetterExchange, Queue domainEventsDeadLetterQueue) {
        return BindingBuilder.bind(domainEventsDeadLetterQueue)
                .to(domainEventsDeadLetterExchange)
                .with("#");
    }

    /**
     * Configures a dedicated {@link SimpleRabbitListenerContainerFactory} that rejects failed
     * messages without requeueing, routing them directly to the configured dead-letter exchange.
     *
     * @param configurer Spring Boot container factory configurer
     * @param connectionFactory RabbitMQ connection factory
     * @return configured listener container factory
     */
    @Bean
    SimpleRabbitListenerContainerFactory domainEventsRabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setDefaultRequeueRejected(false);
        return factory;
    }

    /**
     * Helper that constructs a durable queue with dead-letter exchange routing arguments.
     *
     * @param name queue name
     * @param properties messaging configuration properties
     * @return configured durable queue
     */
    private Queue queue(String name, DomainEventMessagingProperties properties) {
        return new Queue(
                name,
                true,
                false,
                false,
                Map.of("x-dead-letter-exchange", properties.getDeadLetterExchange()));
    }
}
