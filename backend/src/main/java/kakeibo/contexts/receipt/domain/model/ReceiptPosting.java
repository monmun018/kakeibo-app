package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Irreversible record linking a confirmed receipt draft to its canonical ledger transaction. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptPosting {

    private UUID receiptId;
    private UUID transactionId;
    private Long confirmedVersion;
    private String confirmedSnapshot;
    private OffsetDateTime createdAt;

    public ReceiptPosting(
            UUID receiptId, UUID transactionId, Long confirmedVersion, String confirmedSnapshot) {
        this.receiptId = receiptId;
        this.transactionId = transactionId;
        this.confirmedVersion = confirmedVersion;
        this.confirmedSnapshot = confirmedSnapshot;
        this.createdAt = OffsetDateTime.now();
    }
}
