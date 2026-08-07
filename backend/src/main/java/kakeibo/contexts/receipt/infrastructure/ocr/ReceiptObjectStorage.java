package kakeibo.contexts.receipt.infrastructure.ocr;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Stores private receipt artifacts beneath a configured local filesystem root. */
@Component
@RequiredArgsConstructor
public class ReceiptObjectStorage implements ReceiptObjectStoragePort {

  private final ReceiptOcrProperties properties;

  public String buildObjectKey(UUID userId, UUID receiptId, String fileId, String fileName) {
    String safeName = sanitizeFileName(fileName);
    return "receipts/" + userId + "/" + receiptId + "/" + fileId + "-" + safeName;
  }

  public String buildOriginalObjectKey(UUID userId, UUID receiptId, String fileName) {
    String safeName = sanitizeFileName(fileName);
    return "receipts/" + userId + "/" + receiptId + "/original/" + safeName;
  }

  public String buildPreviewObjectKey(UUID userId, UUID receiptId) {
    return "receipts/" + userId + "/" + receiptId + "/preview/thumb.jpg";
  }

  public String buildRawPayloadKey(UUID userId, UUID receiptId, String fileName) {
    return "receipts/" + userId + "/" + receiptId + "/raw/" + sanitizeFileName(fileName);
  }

  public void write(String objectKey, byte[] data) {
    Path target = resolve(objectKey);
    try {
      Files.createDirectories(target.getParent());
      Files.write(target, data);
    } catch (IOException ex) {
      throw new IllegalStateException("Failed to store receipt file", ex);
    }
  }

  public byte[] read(String objectKey) {
    Path target = resolve(objectKey);
    try {
      return Files.readAllBytes(target);
    } catch (IOException ex) {
      throw new IllegalStateException("Failed to read receipt file", ex);
    }
  }

  public boolean exists(String objectKey) {
    return Files.exists(resolve(objectKey));
  }

  public void writeString(String objectKey, String content) {
    write(objectKey, content.getBytes(StandardCharsets.UTF_8));
  }

  public void delete(String objectKey) {
    if (objectKey == null || objectKey.isBlank()) {
      return;
    }
    try {
      Files.deleteIfExists(resolve(objectKey));
    } catch (IOException ex) {
      throw new IllegalStateException("Failed to delete stored receipt file", ex);
    }
  }

  /** Resolves a logical object key and rejects traversal outside the configured storage root. */
  private Path resolve(String objectKey) {
    Path root = Paths.get(properties.getStorageRoot()).normalize().toAbsolutePath();
    Path resolved = root.resolve(objectKey).normalize();
    if (!resolved.startsWith(root)) {
      throw new IllegalArgumentException("Invalid object key path");
    }
    return resolved;
  }

  /** Removes path-control characters while retaining a recognizable bounded file name. */
  private String sanitizeFileName(String name) {
    if (name == null || name.isBlank()) {
      return "file";
    }
    return name.replaceAll("[^a-zA-Z0-9._-]", "_");
  }
}
