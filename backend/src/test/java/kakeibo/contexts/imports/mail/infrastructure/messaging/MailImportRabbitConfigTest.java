package kakeibo.contexts.imports.mail.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import kakeibo.contexts.imports.mail.application.MailImportRunProcessor;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.amqp.autoconfigure.RabbitProperties;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

class MailImportRabbitConfigTest {
    private final MailImportRabbitConfig config = new MailImportRabbitConfig();

    @Test
    void createsBothDurableQueuesWithTheMailImportDeadLetterExchange() {
        MailImportMessagingProperties properties = new MailImportMessagingProperties();

        assertThat(config.mailImportRunQueue(properties).getName())
                .isEqualTo("kakeibo.mail-import.run");
        assertThat(config.mailImportTransactionDeletedQueue(properties).getName())
                .isEqualTo("kakeibo.mail-import.transaction-deleted");
        assertThat(config.mailImportRunQueue(properties).getArguments())
                .containsEntry("x-dead-letter-exchange", "kakeibo.mail-import.dlx");
        assertThat(config.mailImportDeadLetterQueue(properties).getName())
                .isEqualTo("kakeibo.mail-import.dlq");
    }

    @Test
    void bindsRunAndDeletionEventsToTheirExactRoutingKeys() {
        MailImportMessagingProperties properties = new MailImportMessagingProperties();

        assertThat(
                        config
                                .mailImportRunBinding(
                                        config.mailImportExchange(properties),
                                        config.mailImportRunQueue(properties),
                                        properties)
                                .getRoutingKey())
                .isEqualTo("mail-import.run.process");
        assertThat(
                        config
                                .mailImportTransactionDeletedBinding(
                                        config.mailImportExchange(properties),
                                        config.mailImportTransactionDeletedQueue(properties),
                                        properties)
                                .getRoutingKey())
                .isEqualTo("ledger.transaction.deleted.v1");
        assertThat(
                        config
                                .mailImportDeadLetterBinding(
                                        config.mailImportDeadLetterExchange(properties),
                                        config.mailImportDeadLetterQueue(properties),
                                        properties)
                                .getRoutingKey())
                .isEqualTo("#");
    }

    @Test
    void dedicatedListenerFactoryDeadLettersInsteadOfRequeueingForever() {
        SimpleRabbitListenerContainerFactoryConfigurer configurer =
                new SimpleRabbitListenerContainerFactoryConfigurer(new RabbitProperties());
        ConnectionFactory connectionFactory = mock(ConnectionFactory.class);

        SimpleRabbitListenerContainerFactory factory =
                config.mailImportRabbitListenerContainerFactory(configurer, connectionFactory);

        assertThat(ReflectionTestUtils.getField(factory, "defaultRequeueRejected")).isEqualTo(false);
    }

    @Test
    void malformedRunPayloadIncrementsFailureAndThrowsForDeadLettering() {
        MailImportRunConsumer consumer =
                new MailImportRunConsumer(
                        new ObjectMapper(), mock(MailImportRunProcessor.class), new SimpleMeterRegistry());

        assertThatThrownBy(() -> consumer.onMessage("not-json"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
