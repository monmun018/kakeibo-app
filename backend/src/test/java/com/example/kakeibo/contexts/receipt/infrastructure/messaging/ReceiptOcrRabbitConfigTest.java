package com.example.kakeibo.contexts.receipt.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.amqp.RabbitProperties;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.test.util.ReflectionTestUtils;

class ReceiptOcrRabbitConfigTest {

    private final ReceiptOcrRabbitConfig config = new ReceiptOcrRabbitConfig();

    @Test
    void receiptQueue_routesRejectedMessagesToDeadLetterExchange() {
        ReceiptOcrProperties properties = new ReceiptOcrProperties();

        Queue queue = config.receiptOcrQueue(properties);

        assertThat(queue.getArguments())
                .containsEntry("x-dead-letter-exchange", properties.getDeadLetterExchange());
    }

    @Test
    void listenerContainerFactory_disablesDefaultRequeueRejected() {
        SimpleRabbitListenerContainerFactoryConfigurer configurer =
                new SimpleRabbitListenerContainerFactoryConfigurer(new RabbitProperties());
        ConnectionFactory connectionFactory = mock(ConnectionFactory.class);

        SimpleRabbitListenerContainerFactory factory =
                config.receiptOcrRabbitListenerContainerFactory(configurer, connectionFactory);

        assertThat(ReflectionTestUtils.getField(factory, "defaultRequeueRejected")).isEqualTo(false);
    }

    @Test
    void listener_usesDedicatedContainerFactory() throws Exception {
        Method method = ReceiptOcrJobConsumer.class.getDeclaredMethod("onMessage", String.class);
        RabbitListener listener = method.getAnnotation(RabbitListener.class);

        assertThat(listener).isNotNull();
        assertThat(listener.containerFactory()).isEqualTo("receiptOcrRabbitListenerContainerFactory");
    }
}
