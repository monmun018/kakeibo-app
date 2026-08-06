package com.example.kakeibo.contexts.receipt.infrastructure.messaging;

import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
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

@Configuration
public class ReceiptOcrRabbitConfig {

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
    Binding receiptOcrBinding(TopicExchange receiptOcrExchange, Queue receiptOcrQueue, ReceiptOcrProperties properties) {
        return BindingBuilder.bind(receiptOcrQueue).to(receiptOcrExchange).with(properties.getRoutingKey());
    }

    @Bean
    Binding receiptOcrDeadLetterBinding(
            TopicExchange receiptOcrDeadLetterExchange,
            Queue receiptOcrDeadLetterQueue,
            ReceiptOcrProperties properties) {
        return BindingBuilder.bind(receiptOcrDeadLetterQueue).to(receiptOcrDeadLetterExchange).with("#");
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
