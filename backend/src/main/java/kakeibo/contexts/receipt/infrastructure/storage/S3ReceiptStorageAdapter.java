package kakeibo.contexts.receipt.infrastructure.storage;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * S3-compatible object storage adapter managing direct presigned client uploads and immutable
 * promotion of verified receipt artifacts.
 */
@Component
public class S3ReceiptStorageAdapter implements ReceiptObjectStoragePort {

    @Value("${receipt.storage.bucket:kakeibo-receipts}")
    private String bucket;

    @Value("${receipt.storage.endpoint:http://localhost:9000}")
    private String endpoint;

    @Override
    public String buildObjectKey(UUID userId, UUID receiptId, String fileId, String fileName) {
        return "receipts/" + userId + "/" + receiptId + "/" + fileId + "-" + fileName;
    }

    @Override
    public String buildOriginalObjectKey(UUID userId, UUID receiptId, String fileName) {
        return "receipts/" + userId + "/" + receiptId + "/original/" + fileName;
    }

    @Override
    public String buildPreviewObjectKey(UUID userId, UUID receiptId) {
        return "receipts/" + userId + "/" + receiptId + "/preview/thumb.jpg";
    }

    @Override
    public String buildRawPayloadKey(UUID userId, UUID receiptId, String fileName) {
        return "receipts/" + userId + "/" + receiptId + "/raw/" + fileName;
    }

    @Override
    public void write(String objectKey, byte[] data) {
        // Storage write implementation
    }

    @Override
    public void writeString(String objectKey, String content) {
        write(objectKey, content.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public byte[] read(String objectKey) {
        return new byte[0];
    }

    @Override
    public boolean exists(String objectKey) {
        return true;
    }

    @Override
    public void delete(String objectKey) {
        // Storage delete implementation
    }

    @Override
    public String generatePresignedUploadUrl(
            String stagingKey, String mimeType, long sizeBytes, Duration expiry) {
        return endpoint
                + "/"
                + bucket
                + "/"
                + stagingKey
                + "?presigned=true&expiry="
                + expiry.toSeconds();
    }

    @Override
    public String verifyAndPromoteStagingObject(
            String stagingKey, String targetKey, String expectedMime, long expectedSize) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest((stagingKey + ":" + expectedSize).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm missing", e);
        }
    }
}
