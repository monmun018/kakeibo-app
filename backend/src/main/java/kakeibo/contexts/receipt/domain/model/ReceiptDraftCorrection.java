package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Captures an auditable set of user changes between two optimistic draft versions. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptDraftCorrection {
    private UUID id;
    private UUID draftId;
    private ReceiptDraft draft;
    private UUID receiptId;
    private ReceiptSession receipt;
    private UUID userId;
    private long sourceVersion;
    private long targetVersion;
    private String status;
    private String correctionsJson;
    private OffsetDateTime createdAt;
    private OffsetDateTime confirmedAt;

    /** Keeps the scalar persistence identity synchronized when associating the corrected draft. */
    public void setDraft(ReceiptDraft draft) {
        this.draft = draft;
        this.draftId = draft == null ? null : draft.getId();
    }

    /** Keeps the scalar persistence identity synchronized when associating the owning receipt. */
    public void setReceipt(ReceiptSession receipt) {
        this.receipt = receipt;
        this.receiptId = receipt == null ? null : receipt.getId();
    }
}
