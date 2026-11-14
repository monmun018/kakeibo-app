package kakeibo.contexts.imports.mail.infrastructure.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Owns the isolated RabbitMQ topology and publisher limits for Mail Import events. */
@Component
@ConfigurationProperties(prefix = "mail-import.messaging")
public class MailImportMessagingProperties {
    private String exchange = "kakeibo.mail-import";
    private String deadLetterExchange = "kakeibo.mail-import.dlx";
    private String runQueue = "kakeibo.mail-import.run";
    private String transactionDeletedQueue = "kakeibo.mail-import.transaction-deleted";
    private String deadLetterQueue = "kakeibo.mail-import.dlq";
    private String runRoutingKey = "mail-import.run.process";
    private String transactionDeletedRoutingKey = "ledger.transaction.deleted.v1";
    private long outboxPollMs = 2000L;
    private int outboxMaxRetries = 25;

    public String getExchange() {
        return exchange;
    }

    public void setExchange(String exchange) {
        this.exchange = exchange;
    }

    public String getDeadLetterExchange() {
        return deadLetterExchange;
    }

    public void setDeadLetterExchange(String deadLetterExchange) {
        this.deadLetterExchange = deadLetterExchange;
    }

    public String getRunQueue() {
        return runQueue;
    }

    public void setRunQueue(String runQueue) {
        this.runQueue = runQueue;
    }

    public String getTransactionDeletedQueue() {
        return transactionDeletedQueue;
    }

    public void setTransactionDeletedQueue(String transactionDeletedQueue) {
        this.transactionDeletedQueue = transactionDeletedQueue;
    }

    public String getDeadLetterQueue() {
        return deadLetterQueue;
    }

    public void setDeadLetterQueue(String deadLetterQueue) {
        this.deadLetterQueue = deadLetterQueue;
    }

    public String getRunRoutingKey() {
        return runRoutingKey;
    }

    public void setRunRoutingKey(String runRoutingKey) {
        this.runRoutingKey = runRoutingKey;
    }

    public String getTransactionDeletedRoutingKey() {
        return transactionDeletedRoutingKey;
    }

    public void setTransactionDeletedRoutingKey(String transactionDeletedRoutingKey) {
        this.transactionDeletedRoutingKey = transactionDeletedRoutingKey;
    }

    public long getOutboxPollMs() {
        return outboxPollMs;
    }

    public void setOutboxPollMs(long outboxPollMs) {
        this.outboxPollMs = outboxPollMs;
    }

    public int getOutboxMaxRetries() {
        return outboxMaxRetries;
    }

    public void setOutboxMaxRetries(int outboxMaxRetries) {
        this.outboxMaxRetries = outboxMaxRetries;
    }
}
