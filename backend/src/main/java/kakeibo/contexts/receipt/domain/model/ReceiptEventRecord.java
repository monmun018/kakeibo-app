package kakeibo.contexts.receipt.domain.model;

import java.util.UUID;

/** Domain record representing a typed receipt domain or streaming event. */
public record ReceiptEventRecord(
        Long sequence, String type, UUID receiptId, long aggregateVersion, String payload) {

    public Long getSequence() {
        return sequence;
    }

    public String getType() {
        return type;
    }

    public UUID getReceiptId() {
        return receiptId;
    }

    public long getAggregateVersion() {
        return aggregateVersion;
    }

    public String getPayload() {
        return payload;
    }
}
