package kakeibo.platform.realtime;

import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/**
 * Wires the realtime signal broadcaster (RabbitMQ fanout when enabled and available, falling back
 * cleanly to local in-memory delivery in slices) and declares the shared fanout exchange.
 */
@Configuration
public class RealtimeRabbitConfig {

    /**
     * Selects the active {@link RealtimeSignalBroadcaster} using deferred {@link ObjectProvider}
     * resolution so Spring Boot AMQP auto-configuration order never suppresses bean registration.
     *
     * @param rabbitTemplateProvider optional AMQP template provider
     * @param objectMapper Jackson mapper for envelope serialization
     * @param properties realtime configuration properties
     * @param streamHub local SSE hub fallback
     * @return RabbitMQ fanout broadcaster when enabled and available; local broadcaster otherwise
     */
    @Bean
    RealtimeSignalBroadcaster realtimeSignalBroadcaster(
            ObjectProvider<RabbitTemplate> rabbitTemplateProvider,
            ObjectMapper objectMapper,
            RealtimeProperties properties,
            RealtimeStreamHub streamHub) {
        RabbitTemplate rabbitTemplate = rabbitTemplateProvider.getIfAvailable();
        if (properties.isRabbitEnabled() && rabbitTemplate != null) {
            return new RabbitRealtimeSignalBroadcaster(rabbitTemplate, objectMapper, properties);
        }
        return new LocalRealtimeSignalBroadcaster(streamHub);
    }

    /**
     * Declares the durable fanout exchange for thin realtime signals when RabbitMQ fanout is
     * enabled.
     *
     * @param properties realtime configuration properties
     * @return durable fanout exchange
     */
    @Bean
    @ConditionalOnProperty(
            name = "app.realtime.rabbit.enabled",
            havingValue = "true",
            matchIfMissing = true)
    FanoutExchange realtimeSignalsFanoutExchange(RealtimeProperties properties) {
        return new FanoutExchange(properties.getFanoutExchange(), true, false);
    }
}
