package kakeibo.contexts.receipt.infrastructure.messaging;

import java.util.Map;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Defines the RabbitMQ exchanges, queues, dead-letter bindings, and listener factory policy
 * (disabling requeue on rejection) for receipt OCR processing.
 */
@Configuration
public class ReceiptOcrRabbitConfig {

    public static final String RECEIPT_EVENTS_FANOUT = "receipt.events.fanout";

    @Bean
    FanoutExchange receiptEventsFanoutExchange() {
        return new FanoutExchange(RECEIPT_EVENTS_FANOUT, true, false);
    }

    @Bean
    TopicExchange receiptOcrExchange(ReceiptOcrProperties properties) {
        return new TopicExchange(properties.getExchange(), true, false);
    }

    @Bean
    TopicExchange receiptOcrDeadLetterExchange(ReceiptOcrProperties properties) {
        return new TopicExchange(properties.getDeadLetterExchange(), true, false);
    }

    @Bean
    Queue receiptOcrQueue(ReceiptOcrProperties properties) {
        return new Queue(
                properties.getQueue(),
                true,
                false,
                false,
                Map.of("x-dead-letter-exchange", properties.getDeadLetterExchange()));
    }

    @Bean
    Queue receiptOcrDeadLetterQueue(ReceiptOcrProperties properties) {
        return new Queue(properties.getDeadLetterQueue(), true);
    }

    @Bean
    Binding receiptOcrBinding(
            TopicExchange receiptOcrExchange, Queue receiptOcrQueue, ReceiptOcrProperties properties) {
        return BindingBuilder.bind(receiptOcrQueue)
                .to(receiptOcrExchange)
                .with(properties.getRoutingKey());
    }

    @Bean
    Binding receiptOcrDeadLetterBinding(
            TopicExchange receiptOcrDeadLetterExchange,
            Queue receiptOcrDeadLetterQueue,
            ReceiptOcrProperties properties) {
        return BindingBuilder.bind(receiptOcrDeadLetterQueue)
                .to(receiptOcrDeadLetterExchange)
                .with("#");
    }

    @Bean
    SimpleRabbitListenerContainerFactory receiptOcrRabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setDefaultRequeueRejected(false);
        return factory;
    }
}
