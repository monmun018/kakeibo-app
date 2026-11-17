package kakeibo.platform.realtime;

import java.util.UUID;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * RabbitMQ-backed {@link RealtimeSignalBroadcaster} that publishes thin realtime signals to the
 * shared fanout exchange so every backend replica can push to its connected SSE subscribers.
 */
public class RabbitRealtimeSignalBroadcaster implements RealtimeSignalBroadcaster {

    private static final String EMPTY_ROUTING_KEY = "";

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final RealtimeProperties properties;

    /**
     * Creates a fanout broadcaster backed by RabbitMQ and Jackson serialization.
     *
     * @param rabbitTemplate Spring AMQP template
     * @param objectMapper Jackson mapper for envelope serialization
     * @param properties realtime configuration properties
     */
    public RabbitRealtimeSignalBroadcaster(
            RabbitTemplate rabbitTemplate,
            ObjectMapper objectMapper,
            RealtimeProperties properties) {
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    /** {@inheritDoc} */
    @Override
    public void broadcast(String userId, RealtimeSignal signal) {
        String payloadJson =
                objectMapper.writeValueAsString(new RealtimeSignalFanoutPayload(userId, signal));
        rabbitTemplate.convertAndSend(properties.getFanoutExchange(), EMPTY_ROUTING_KEY, payloadJson);
    }

    /** {@inheritDoc} */
    @Override
    public void broadcastSessionRevocation(String userId, UUID sessionId) {
        String payloadJson =
                objectMapper.writeValueAsString(
                        RealtimeSignalFanoutPayload.sessionRevoked(userId, sessionId));
        rabbitTemplate.convertAndSend(properties.getFanoutExchange(), EMPTY_ROUTING_KEY, payloadJson);
    }
}
