package kakeibo.contexts.imports.mail.infrastructure.messaging;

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

/** Declares Mail Import's dedicated queues, dead-letter path and listener policy. */
@Configuration
public class MailImportRabbitConfig {
    @Bean
    TopicExchange mailImportExchange(MailImportMessagingProperties properties) {
        return new TopicExchange(properties.getExchange(), true, false);
    }

    @Bean
    TopicExchange mailImportDeadLetterExchange(MailImportMessagingProperties properties) {
        return new TopicExchange(properties.getDeadLetterExchange(), true, false);
    }

    @Bean
    Queue mailImportRunQueue(MailImportMessagingProperties properties) {
        return queue(properties.getRunQueue(), properties);
    }

    @Bean
    Queue mailImportTransactionDeletedQueue(MailImportMessagingProperties properties) {
        return queue(properties.getTransactionDeletedQueue(), properties);
    }

    @Bean
    Queue mailImportDeadLetterQueue(MailImportMessagingProperties properties) {
        return new Queue(properties.getDeadLetterQueue(), true);
    }

    @Bean
    Binding mailImportRunBinding(
            TopicExchange mailImportExchange,
            Queue mailImportRunQueue,
            MailImportMessagingProperties properties) {
        return BindingBuilder.bind(mailImportRunQueue)
                .to(mailImportExchange)
                .with(properties.getRunRoutingKey());
    }

    @Bean
    Binding mailImportTransactionDeletedBinding(
            TopicExchange mailImportExchange,
            Queue mailImportTransactionDeletedQueue,
            MailImportMessagingProperties properties) {
        return BindingBuilder.bind(mailImportTransactionDeletedQueue)
                .to(mailImportExchange)
                .with(properties.getTransactionDeletedRoutingKey());
    }

    @Bean
    Binding mailImportDeadLetterBinding(
            TopicExchange mailImportDeadLetterExchange,
            Queue mailImportDeadLetterQueue,
            MailImportMessagingProperties properties) {
        return BindingBuilder.bind(mailImportDeadLetterQueue)
                .to(mailImportDeadLetterExchange)
                .with("#");
    }

    @Bean
    SimpleRabbitListenerContainerFactory mailImportRabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setDefaultRequeueRejected(false);
        return factory;
    }

    private Queue queue(String name, MailImportMessagingProperties properties) {
        return new Queue(
                name,
                true,
                false,
                false,
                Map.of("x-dead-letter-exchange", properties.getDeadLetterExchange()));
    }
}
