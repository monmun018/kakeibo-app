package kakeibo.contexts.receipt.application.port;

import java.util.UUID;

public interface ReceiptObjectStoragePort {
  String buildObjectKey(UUID userId, UUID receiptId, String fileId, String fileName);

  String buildOriginalObjectKey(UUID userId, UUID receiptId, String fileName);

  String buildPreviewObjectKey(UUID userId, UUID receiptId);

  String buildRawPayloadKey(UUID userId, UUID receiptId, String fileName);

  void write(String objectKey, byte[] data);

  void writeString(String objectKey, String content);

  byte[] read(String objectKey);

  boolean exists(String objectKey);

  void delete(String objectKey);
}
