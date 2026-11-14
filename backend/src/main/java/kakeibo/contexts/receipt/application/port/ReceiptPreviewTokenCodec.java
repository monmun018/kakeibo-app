package kakeibo.contexts.receipt.application.port;

import java.time.Duration;
import java.util.UUID;

/** Issues and validates scoped, short-lived authorization for receipt preview content. */
public interface ReceiptPreviewTokenCodec {
    /** Creates a token limited to one user, one receipt and the supplied lifetime. */
    String generate(UUID userId, UUID receiptId, Duration ttl);

    /** Parses and validates a token, failing when its signature or lifetime is invalid. */
    PreviewClaims parse(String token);

    /** Verified ownership claims carried by a preview token. */
    record PreviewClaims(UUID userId, UUID receiptId) {}
}
