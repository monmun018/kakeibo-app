package kakeibo.platform.realtime;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties governing the shared SSE transport, subscriber backpressure bounds,
 * heartbeat cadence, and multi-replica RabbitMQ fanout exchange.
 */
@Component
@ConfigurationProperties(prefix = "app.realtime")
public class RealtimeProperties {

    private static final long DEFAULT_EMITTER_TIMEOUT_MS = 600_000L;
    private static final long DEFAULT_HEARTBEAT_DELAY_MS = 20_000L;
    private static final int DEFAULT_MAX_SUBSCRIBER_QUEUE_SIZE = 128;
    private static final String DEFAULT_FANOUT_EXCHANGE = "kakeibo.realtime.signals.fanout";

    private long emitterTimeoutMs = DEFAULT_EMITTER_TIMEOUT_MS;
    private long heartbeatDelayMs = DEFAULT_HEARTBEAT_DELAY_MS;
    private int maxSubscriberQueueSize = DEFAULT_MAX_SUBSCRIBER_QUEUE_SIZE;
    private boolean rabbitEnabled = true;
    private String fanoutExchange = DEFAULT_FANOUT_EXCHANGE;

    /**
     * Returns the SSE emitter idle timeout in milliseconds before the server closes the stream for
     * clean client reconnection.
     *
     * @return emitter timeout in milliseconds
     */
    public long getEmitterTimeoutMs() {
        return emitterTimeoutMs;
    }

    /**
     * Sets the SSE emitter idle timeout in milliseconds.
     *
     * @param emitterTimeoutMs emitter timeout in milliseconds
     */
    public void setEmitterTimeoutMs(long emitterTimeoutMs) {
        this.emitterTimeoutMs = emitterTimeoutMs;
    }

    /**
     * Returns the fixed delay between SSE keepalive heartbeat comments in milliseconds.
     *
     * @return heartbeat interval in milliseconds
     */
    public long getHeartbeatDelayMs() {
        return heartbeatDelayMs;
    }

    /**
     * Sets the fixed delay between SSE keepalive heartbeat comments in milliseconds.
     *
     * @param heartbeatDelayMs heartbeat interval in milliseconds
     */
    public void setHeartbeatDelayMs(long heartbeatDelayMs) {
        this.heartbeatDelayMs = heartbeatDelayMs;
    }

    /**
     * Returns the maximum number of outbound SSE entries buffered per subscriber before evicting
     * slow consumers.
     *
     * @return bounded per-subscriber queue capacity
     */
    public int getMaxSubscriberQueueSize() {
        return maxSubscriberQueueSize;
    }

    /**
     * Sets the bounded outbound queue capacity per subscriber.
     *
     * @param maxSubscriberQueueSize bounded per-subscriber queue capacity
     */
    public void setMaxSubscriberQueueSize(int maxSubscriberQueueSize) {
        this.maxSubscriberQueueSize = maxSubscriberQueueSize;
    }

    /**
     * Returns whether RabbitMQ fanout distribution across backend replicas is enabled.
     *
     * @return {@code true} when multi-replica RabbitMQ fanout is enabled
     */
    public boolean isRabbitEnabled() {
        return rabbitEnabled;
    }

    /**
     * Enables or disables RabbitMQ fanout distribution across backend replicas.
     *
     * @param rabbitEnabled {@code true} to fan out signals over RabbitMQ
     */
    public void setRabbitEnabled(boolean rabbitEnabled) {
        this.rabbitEnabled = rabbitEnabled;
    }

    /**
     * Returns the durable RabbitMQ fanout exchange name for realtime signal broadcast.
     *
     * @return fanout exchange name
     */
    public String getFanoutExchange() {
        return fanoutExchange;
    }

    /**
     * Sets the RabbitMQ fanout exchange name used for realtime signal broadcast.
     *
     * @param fanoutExchange fanout exchange name
     */
    public void setFanoutExchange(String fanoutExchange) {
        this.fanoutExchange = fanoutExchange;
    }
}
