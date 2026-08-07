package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ReceiptDraftCorrection {
  private UUID id;
  private UUID draftId;
  private UUID receiptId;
  private UUID userId;
  private long sourceVersion;
  private long targetVersion;
  private String status;
  private String correctionsJson;
  private OffsetDateTime createdAt;
  private OffsetDateTime confirmedAt;
}
