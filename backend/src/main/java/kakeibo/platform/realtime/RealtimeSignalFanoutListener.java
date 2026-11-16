package kakeibo.platform.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Per-replica RabbitMQ listener bound to an exclusive auto-delete queue on the shared realtime
 * fanout exchange, delivering received signals to local SSE subscribers in {@link
 * RealtimeStreamHub}.
 */
@Component
@ConditionalOnProperty(
        name = "app.realtime.rabbit.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class RealtimeSignalFanoutListener {

    private static final Logger log = LoggerFactory.getLogger(RealtimeSignalFanoutListener.class);

    private final RealtimeStreamHub streamHub;
    private final ObjectMapper objectMapper;

    /**
     * Constructs the replica fanout consumer.
     *
     * @param streamHub local SSE subscription hub
     * @param objectMapper Jackson mapper for payload deserialization
     */
    public RealtimeSignalFanoutListener(RealtimeStreamHub streamHub, ObjectMapper objectMapper) {
        this.streamHub = streamHub;
        this.objectMapper = objectMapper;
    }

    /**
     * Receives a fanout realtime signal message and dispatches it to matching local SSE sessions.
     *
     * <p>Malformed JSON, null/incomplete payloads, or unexpected deserialization errors are logged
     * at warning level and discarded so a poison message never blocks or disrupts consumer delivery.
     *
     * @param rawPayload JSON representation of {@link RealtimeSignalFanoutPayload}
     */
    @RabbitListener(
            bindings =
                    @QueueBinding(
                            value = @Queue(value = "", autoDelete = "true", exclusive = "true"),
                            exchange =
                                    @Exchange(
                                            value =
                                                    "${app.realtime.fanout-exchange:kakeibo.realtime.signals.fanout}",
                                            type = ExchangeTypes.FANOUT)))
    public void onRealtimeSignal(String rawPayload) {
        try {
            RealtimeSignalFanoutPayload message =
                    objectMapper.readValue(rawPayload, RealtimeSignalFanoutPayload.class);
            if (message == null || message.userId() == null) {
                return;
            }
            if (RealtimeSignalFanoutPayload.CONTROL_SESSION_REVOKED.equals(message.controlType())) {
                streamHub.evictRevokedSubscriptions(message.userId(), message.sessionId());
                return;
            }
            if (message.signal() == null) {
                return;
            }
            streamHub.deliverSignalLocal(message.userId(), message.signal());
        } catch (Exception ex) {
            log.warn("Failed to process realtime signal fanout message: {}", ex.getMessage());
        }
    }
}
