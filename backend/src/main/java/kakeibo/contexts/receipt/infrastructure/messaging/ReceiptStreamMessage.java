package kakeibo.contexts.receipt.infrastructure.messaging;

import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptEvent;

/** Carries durable receipt event metadata across the RabbitMQ fanout. */
record ReceiptStreamMessage(
        UUID ownerId, String type, long sequence, UUID receiptId, long version, String payload) {

    static ReceiptStreamMessage from(ReceiptEvent event) {
        return new ReceiptStreamMessage(
                event.getOwnerId(),
                event.getEventType(),
                event.getSequence(),
                event.getReceiptId(),
                event.getAggregateVersion(),
                event.getPayload());
    }

    boolean valid() {
        return ownerId != null
                && receiptId != null
                && type != null
                && !type.isBlank()
                && sequence > 0
                && version >= 0
                && payload != null;
    }
}
