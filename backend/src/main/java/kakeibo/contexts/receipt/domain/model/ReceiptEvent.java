package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Durable domain outbox and SSE stream replay event with monotonic per-user sequence numbering. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptEvent {

    private UUID id;
    private UUID ownerId;
    private Long sequence;
    private UUID receiptId;
    private Long aggregateVersion;
    private String eventType;
    private String payload;
    private OffsetDateTime publishedAt;
    private OffsetDateTime createdAt;

    public ReceiptEvent(
            UUID id,
            UUID ownerId,
            Long sequence,
            UUID receiptId,
            Long aggregateVersion,
            String eventType,
            String payload) {
        this.id = id;
        this.ownerId = ownerId;
        this.sequence = sequence;
        this.receiptId = receiptId;
        this.aggregateVersion = aggregateVersion;
        this.eventType = eventType;
        this.payload = payload;
        this.createdAt = OffsetDateTime.now();
    }
}
