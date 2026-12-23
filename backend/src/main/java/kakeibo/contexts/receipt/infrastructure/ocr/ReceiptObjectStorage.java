package kakeibo.contexts.receipt.infrastructure.ocr;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptUploadContent;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** Stores private receipt artifacts beneath a configured local filesystem root. */
@Component
@Primary
@RequiredArgsConstructor
public class ReceiptObjectStorage implements ReceiptObjectStoragePort {

    private static final int IO_BUFFER_BYTES = 64 * 1024;
    private static final int HEADER_PROBE_BYTES = 16;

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

    @Override
    public void writeStream(
            String objectKey, InputStream data, String expectedMime, long expectedSize) {
        String tempKey = writeTempStream(objectKey, data, expectedMime, expectedSize);
        boolean published = false;
        try {
            publishTempStagingObject(tempKey, objectKey);
            published = true;
        } finally {
            if (!published) {
                delete(tempKey);
            }
        }
    }

    @Override
    public String writeTempStream(
            String stagingKey, InputStream data, String expectedMime, long expectedSize) {
        String tempKey = stagingKey + "." + UUID.randomUUID() + ".tmp";
        Path temp = resolve(tempKey);
        boolean completed = false;
        try {
            Files.createDirectories(temp.getParent());
            byte[] buffer = new byte[IO_BUFFER_BYTES];
            byte[] header = new byte[HEADER_PROBE_BYTES];
            int headerLen = 0;
            long total = 0;
            long maxAllowed = Math.min(expectedSize, ReceiptUploadIntentService.MAX_FILE_SIZE_BYTES);
            try (OutputStream out = Files.newOutputStream(temp)) {
                int read;
                while ((read = data.read(buffer)) != -1) {
                    if (headerLen < HEADER_PROBE_BYTES) {
                        int copy = Math.min(HEADER_PROBE_BYTES - headerLen, read);
                        System.arraycopy(buffer, 0, header, headerLen, copy);
                        headerLen += copy;
                    }
                    total += read;
                    if (total > maxAllowed) {
                        throw new IllegalArgumentException(
                                "Receipt content size does not match upload declaration");
                    }
                    out.write(buffer, 0, read);
                }
            }
            ReceiptUploadContent.validateHeaderAndSize(header, headerLen, expectedMime, total, expectedSize);
            completed = true;
            return tempKey;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store receipt file", ex);
        } finally {
            if (!completed) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // Best-effort cleanup of incomplete temp file.
                }
            }
        }
    }

    @Override
    public void publishTempStagingObject(String tempKey, String stagingKey) {
        promoteFile(tempKey, stagingKey);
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

    @Override
    public String generatePresignedUploadUrl(
            String stagingKey, String mimeType, long sizeBytes, java.time.Duration expiry) {
        return "http://localhost:8080/storage/mock-upload/" + stagingKey;
    }

    @Override
    public String verifyAndPromoteStagingObject(
            String stagingKey, String targetKey, String expectedMime, long expectedSize) {
        if (!exists(stagingKey) && !exists(targetKey)) {
            throw new IllegalArgumentException("Receipt staging file is missing");
        }
        if (exists(stagingKey)) {
            Path target = resolve(targetKey);
            Path snapshot = null;
            try {
                Files.createDirectories(target.getParent());
                snapshot =
                        target.getParent()
                                .resolve("." + target.getFileName() + "." + UUID.randomUUID() + ".promote.tmp");
                // Snapshot atomically before hashing so a concurrent staging write cannot swap the
                // promoted bytes after the SHA-256 digest is computed.
                moveAtomically(resolve(stagingKey), snapshot);
                String sha256 = verifyAndDigestFile(snapshot, expectedMime, expectedSize);
                moveAtomically(snapshot, target);
                snapshot = null;
                return sha256;
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to promote receipt staging file", ex);
            } finally {
                if (snapshot != null) {
                    try {
                        Files.deleteIfExists(snapshot);
                    } catch (IOException ignored) {
                        // Best-effort cleanup of temporary promotion snapshot.
                    }
                }
            }
        }
        return verifyAndDigestFile(resolve(targetKey), expectedMime, expectedSize);
    }

    private String verifyAndDigestFile(Path source, String expectedMime, long expectedSize) {
        try {
            long actualSize = Files.size(source);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] header = new byte[HEADER_PROBE_BYTES];
            int headerLen = 0;
            byte[] buffer = new byte[IO_BUFFER_BYTES];
            try (DigestInputStream in = new DigestInputStream(Files.newInputStream(source), digest)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (headerLen < HEADER_PROBE_BYTES) {
                        int copy = Math.min(HEADER_PROBE_BYTES - headerLen, read);
                        System.arraycopy(buffer, 0, header, headerLen, copy);
                        headerLen += copy;
                    }
                }
            }
            ReceiptUploadContent.validateHeaderAndSize(
                    header, headerLen, expectedMime, actualSize, expectedSize);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read receipt file", ex);
        }
    }

    private void promoteFile(String stagingKey, String targetKey) {
        Path target = resolve(targetKey);
        try {
            Files.createDirectories(target.getParent());
            moveAtomically(resolve(stagingKey), target);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to promote receipt staging file", ex);
        }
    }

    private void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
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
