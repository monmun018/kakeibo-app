package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Audit log of an individual autosave revision made to a draft. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptDraftRevision {

    private UUID id;
    private UUID draftId;
    private Long version;
    private UUID actorId;
    private String patchData;
    private String reason;
    private OffsetDateTime createdAt;
}
