package kakeibo.platform.messaging.domain;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties for the shared domain events messaging topology and outbox publisher.
 *
 * <p>Controls the central domain-events topic exchange, target queues (Notifications and Budget),
 * dead-letter exchange/queue configuration, and outbox polling parameters.
 */
@Component
@ConfigurationProperties(prefix = "app.domain-events")
public class DomainEventMessagingProperties {

    private String exchange = "kakeibo.domain-events";
    private String notificationQueue = "kakeibo.notifications.projection";
    private String budgetQueue = "kakeibo.budget.transaction-events";
    private String deadLetterExchange = "kakeibo.domain-events.dlx";
    private String deadLetterQueue = "kakeibo.domain-events.dlq";
    private long outboxPollMs = 2000L;
    private int outboxMaxRetries = 25;
    private long publishConfirmTimeoutMs = 5000L;

    /**
     * Returns the name of the main domain-events topic exchange.
     *
     * @return the domain events exchange name
     */
    public String getExchange() {
        return exchange;
    }

    /**
     * Sets the name of the main domain-events topic exchange.
     *
     * @param exchange the exchange name to set
     */
    public void setExchange(String exchange) {
        this.exchange = exchange;
    }

    /**
     * Returns the name of the notifications projection queue.
     *
     * @return the notifications queue name
     */
    public String getNotificationQueue() {
        return notificationQueue;
    }

    /**
     * Sets the name of the notifications projection queue.
     *
     * @param notificationQueue the notifications queue name to set
     */
    public void setNotificationQueue(String notificationQueue) {
        this.notificationQueue = notificationQueue;
    }

    /**
     * Returns the name of the budget transaction events queue.
     *
     * @return the budget events queue name
     */
    public String getBudgetQueue() {
        return budgetQueue;
    }

    /**
     * Sets the name of the budget transaction events queue.
     *
     * @param budgetQueue the budget events queue name to set
     */
    public void setBudgetQueue(String budgetQueue) {
        this.budgetQueue = budgetQueue;
    }

    /**
     * Returns the dead-letter exchange name for domain events.
     *
     * @return the dead-letter exchange name
     */
    public String getDeadLetterExchange() {
        return deadLetterExchange;
    }

    /**
     * Sets the dead-letter exchange name for domain events.
     *
     * @param deadLetterExchange the dead-letter exchange name to set
     */
    public void setDeadLetterExchange(String deadLetterExchange) {
        this.deadLetterExchange = deadLetterExchange;
    }

    /**
     * Returns the dead-letter queue name for unprocessable domain events.
     *
     * @return the dead-letter queue name
     */
    public String getDeadLetterQueue() {
        return deadLetterQueue;
    }

    /**
     * Sets the dead-letter queue name for unprocessable domain events.
     *
     * @param deadLetterQueue the dead-letter queue name to set
     */
    public void setDeadLetterQueue(String deadLetterQueue) {
        this.deadLetterQueue = deadLetterQueue;
    }

    /**
     * Returns the polling delay in milliseconds between outbox publisher runs.
     *
     * @return polling interval in milliseconds
     */
    public long getOutboxPollMs() {
        return outboxPollMs;
    }

    /**
     * Sets the polling delay in milliseconds between outbox publisher runs.
     *
     * @param outboxPollMs polling interval in milliseconds to set
     */
    public void setOutboxPollMs(long outboxPollMs) {
        this.outboxPollMs = outboxPollMs;
    }

    /**
     * Returns the maximum retry count for publishable outbox events before abandoning.
     *
     * @return maximum retry count
     */
    public int getOutboxMaxRetries() {
        return outboxMaxRetries;
    }

    /**
     * Sets the maximum retry count for publishable outbox events before abandoning.
     *
     * @param outboxMaxRetries maximum retry count to set
     */
    public void setOutboxMaxRetries(int outboxMaxRetries) {
        this.outboxMaxRetries = outboxMaxRetries;
    }

    /**
     * Returns the timeout in milliseconds to wait for broker publisher confirmations.
     *
     * @return publisher confirmation timeout in milliseconds
     */
    public long getPublishConfirmTimeoutMs() {
        return publishConfirmTimeoutMs;
    }

    /**
     * Sets the timeout in milliseconds to wait for broker publisher confirmations.
     *
     * @param publishConfirmTimeoutMs publisher confirmation timeout in milliseconds to set
     */
    public void setPublishConfirmTimeoutMs(long publishConfirmTimeoutMs) {
        this.publishConfirmTimeoutMs = publishConfirmTimeoutMs;
    }
}
