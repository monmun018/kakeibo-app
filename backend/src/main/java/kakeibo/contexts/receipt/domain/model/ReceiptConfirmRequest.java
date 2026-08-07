package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ReceiptConfirmRequest {
  private UUID id;
  private UUID draftId;
  private ReceiptDraft draft;
  private UUID receiptId;
  private ReceiptSession receipt;
  private UUID userId;
  private String idempotencyKey;
  private String requestHash;
  private String status;
  private UUID transactionId;
  private String responseJson;
  private OffsetDateTime createdAt;
  private OffsetDateTime updatedAt;

  public void setDraft(ReceiptDraft draft) {
    this.draft = draft;
    this.draftId = draft == null ? null : draft.getId();
  }

  public void setReceipt(ReceiptSession receipt) {
    this.receipt = receipt;
    this.receiptId = receipt == null ? null : receipt.getId();
  }
}
