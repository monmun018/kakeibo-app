package kakeibo.contexts.dataportability.backup.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Aggregate root tracking the uploaded backup archive validation, strategy selection, and commit.
 */
public record RestoreSession(
    UUID id,
    UUID userId,
    RestoreStrategy strategy,
    RestoreStatus status,
    String manifestJson,
    String previewJson,
    String filePath,
    String errorMessage,
    OffsetDateTime createdAt,
    OffsetDateTime completedAt,
    OffsetDateTime expiresAt) {

  /** Enforces core invariants for persisted restore sessions. */
  public RestoreSession {
    if (id == null) {
      throw new IllegalArgumentException("Session ID is required");
    }
    if (userId == null) {
      throw new IllegalArgumentException("User ID is required");
    }
    if (status == null) {
      throw new IllegalArgumentException("Restore status is required");
    }
    if (manifestJson == null || manifestJson.isBlank()) {
      throw new IllegalArgumentException("Manifest JSON is required");
    }
  }

  /** Marks the restore session as COMMITTED with applied strategy and completion timestamp. */
  public RestoreSession markCommitted(RestoreStrategy strategy, OffsetDateTime completedAt) {
    return new RestoreSession(
        id,
        userId,
        strategy,
        RestoreStatus.COMMITTED,
        manifestJson,
        previewJson,
        filePath,
        null,
        createdAt,
        completedAt,
        expiresAt);
  }

  /** Marks the restore session as FAILED with error explanation. */
  public RestoreSession markFailed(String errorMessage, OffsetDateTime completedAt) {
    return new RestoreSession(
        id,
        userId,
        strategy,
        RestoreStatus.FAILED,
        manifestJson,
        previewJson,
        filePath,
        errorMessage,
        createdAt,
        completedAt,
        expiresAt);
  }

  /** Marks the session as EXPIRED and clears references to the temporary backup file. */
  public RestoreSession markExpired() {
    return new RestoreSession(
        id,
        userId,
        strategy,
        RestoreStatus.EXPIRED,
        manifestJson,
        previewJson,
        null,
        errorMessage,
        createdAt,
        completedAt,
        expiresAt);
  }
}
