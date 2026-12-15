package kakeibo.contexts.receipt.infrastructure.messaging;

import kakeibo.contexts.receipt.application.ReceiptEventStreamService;
import kakeibo.contexts.receipt.application.ReceiptJsonCodec;
import kakeibo.contexts.receipt.domain.ReceiptEventRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

/**
 * Consumes events broadcasted to RabbitMQ receipt.events.fanout and forwards them to the in-memory
 * SSE stream service for client push delivery.
 */
@Component
@ConditionalOnProperty(
        name = "receipt.events.stream.rabbit.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class ReceiptRabbitStreamConsumer {

    private static final Logger log = LoggerFactory.getLogger(ReceiptRabbitStreamConsumer.class);

    private final ReceiptEventStreamService streamService;
    private final ReceiptJsonCodec jsonCodec;

    public ReceiptRabbitStreamConsumer(
            ReceiptEventStreamService streamService, ReceiptJsonCodec jsonCodec) {
        this.streamService = streamService;
        this.jsonCodec = jsonCodec;
    }

    @RabbitListener(
            bindings =
                    @QueueBinding(
                            value = @Queue(value = "", autoDelete = "true", exclusive = "true"),
                            exchange =
                                    @Exchange(
                                            value = ReceiptOcrRabbitConfig.RECEIPT_EVENTS_FANOUT,
                                            type = ExchangeTypes.FANOUT)))
    public void onReceiptEvent(String message) {
        ReceiptStreamMessage event =
                jsonCodec.read(message, new TypeReference<ReceiptStreamMessage>() {}, null);
        if (event == null || !event.valid()) {
            log.warn("Ignoring invalid receipt stream message");
            return;
        }

        ReceiptEventRecord record =
                new ReceiptEventRecord(
                        event.sequence(), event.type(), event.receiptId(), event.version(), event.payload());
        streamService.deliverLiveEvent(event.ownerId().toString(), record);
    }
}
