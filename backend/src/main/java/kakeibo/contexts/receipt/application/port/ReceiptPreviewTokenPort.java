package kakeibo.contexts.receipt.application.port;

import java.time.Duration;
import java.util.UUID;

public interface ReceiptPreviewTokenPort {
  String generate(UUID userId, UUID receiptId, Duration ttl);

  PreviewClaims parse(String token);

  record PreviewClaims(UUID userId, UUID receiptId) {}
}
