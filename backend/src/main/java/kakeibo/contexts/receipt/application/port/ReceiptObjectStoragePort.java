package kakeibo.contexts.receipt.application.port;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.UUID;

/** Defines object naming and binary persistence capabilities required by receipt workflows. */
public interface ReceiptObjectStoragePort {
    /** Builds a collision-resistant key for one uploaded file in a receipt session. */
    String buildObjectKey(UUID userId, UUID receiptId, String fileId, String fileName);

    /** Builds the canonical key for the original receipt payload. */
    String buildOriginalObjectKey(UUID userId, UUID receiptId, String fileName);

    /** Builds the canonical key for a derived receipt preview. */
    String buildPreviewObjectKey(UUID userId, UUID receiptId);

    /** Builds a private key for transient OCR or parser audit payload. */
    String buildRawPayloadKey(UUID userId, UUID receiptId, String fileName);

    /** Replaces the object at the key with the supplied bytes. */
    void write(String objectKey, byte[] data);

    /**
     * Streams payload bytes to storage while verifying expected MIME signature and exact size.
     * Implementations should avoid buffering the full object in memory when possible.
     */
    default void writeStream(
            String objectKey, InputStream data, String expectedMime, long expectedSize) {
        try {
            write(objectKey, data.readAllBytes());
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to read receipt upload stream", ex);
        }
    }

    /**
     * Streams and validates payload bytes into a private temp object alongside {@code stagingKey}
     * without overwriting the live staging object. Returns the temporary object key to be passed to
     * {@link #publishTempStagingObject(String, String)} or {@link #delete(String)}.
     */
    default String writeTempStream(
            String stagingKey, InputStream data, String expectedMime, long expectedSize) {
        String tempKey = stagingKey + "." + UUID.randomUUID() + ".tmp";
        writeStream(tempKey, data, expectedMime, expectedSize);
        return tempKey;
    }

    /** Atomically publishes a previously written temp object to the target staging key. */
    default void publishTempStagingObject(String tempKey, String stagingKey) {
        byte[] content = read(tempKey);
        write(stagingKey, content);
        delete(tempKey);
    }

    /** Stores UTF-8 diagnostic content at the supplied private object key. */
    void writeString(String objectKey, String content);

    /** Loads the complete object or fails when the key cannot be read. */
    byte[] read(String objectKey);

    /** Checks whether an object is currently available for reading. */
    boolean exists(String objectKey);

    /** Deletes an object when present; missing objects are treated as already deleted. */
    void delete(String objectKey);

    /** Generates a presigned PUT URL for direct staging upload by the client. */
    String generatePresignedUploadUrl(
            String stagingKey, String mimeType, long sizeBytes, Duration expiry);

    /**
     * Verifies that the object exists in staging, copies it to the immutable target key, and returns
     * its SHA-256 hash.
     */
    String verifyAndPromoteStagingObject(
            String stagingKey, String targetKey, String expectedMime, long expectedSize);
}
