package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Strictly monotonic per-user sequence cursor allocator for ordered event streaming. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptEventCursor {

    private UUID ownerId;
    private Long lastSequence = 0L;
    private OffsetDateTime updatedAt;

    public ReceiptEventCursor(UUID ownerId, Long lastSequence) {
        this.ownerId = ownerId;
        this.lastSequence = lastSequence;
        this.updatedAt = OffsetDateTime.now();
    }
}
