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
  private UUID receiptId;
  private UUID userId;
  private String idempotencyKey;
  private String requestHash;
  private String status;
  private UUID transactionId;
  private String responseJson;
  private OffsetDateTime createdAt;
  private OffsetDateTime updatedAt;
}
