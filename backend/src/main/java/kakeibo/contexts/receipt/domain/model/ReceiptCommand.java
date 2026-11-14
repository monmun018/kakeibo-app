package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Idempotency ledger recording mutation intents and cached responses. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptCommand {

    private UUID id;
    private UUID ownerId;
    private String idempotencyKey;
    private String commandType;
    private String requestHash;
    private String storedResponse;
    private ReceiptCommandStatus status = ReceiptCommandStatus.STARTED;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
