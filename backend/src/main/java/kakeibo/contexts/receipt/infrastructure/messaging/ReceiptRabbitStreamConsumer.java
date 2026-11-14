package kakeibo.contexts.receipt.infrastructure.messaging;

import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptEventStreamService;
import kakeibo.contexts.receipt.application.ReceiptJsonCodec;
import kakeibo.contexts.receipt.domain.model.ReceiptEventRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

/**
 * Consumes events broadcasted to RabbitMQ receipt.events.fanout and forwards them to the in-memory
 * SSE stream service for client push delivery.
 */
@Component
@ConditionalOnBean(ConnectionFactory.class)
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
        try {
            Map<String, Object> map =
                    jsonCodec.read(message, new TypeReference<Map<String, Object>>() {}, null);
            if (map == null) {
                return;
            }
            Object ownerObj = map.get("ownerId");
            if (ownerObj == null) {
                return;
            }
            String ownerId = ownerObj.toString();

            Long sequence =
                    map.get("sequence") != null ? Long.valueOf(map.get("sequence").toString()) : null;
            String eventType = map.get("type") != null ? map.get("type").toString() : "receipt.updated";
            UUID receiptId =
                    map.get("receiptId") != null ? UUID.fromString(map.get("receiptId").toString()) : null;
            long version =
                    map.get("version") != null ? Long.parseLong(map.get("version").toString()) : 1L;

            ReceiptEventRecord record =
                    new ReceiptEventRecord(sequence, eventType, receiptId, version, message);
            streamService.simulateLiveBroadcastDelivery(ownerId, record);
        } catch (Exception e) {
            log.warn("Failed to process message from receipt events fanout: {}", e.getMessage());
        }
    }
}
