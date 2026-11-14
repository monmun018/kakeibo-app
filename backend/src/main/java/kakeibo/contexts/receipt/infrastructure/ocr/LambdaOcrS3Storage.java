package kakeibo.contexts.receipt.infrastructure.ocr;

import kakeibo.platform.id.UuidGenerator;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Component
public class LambdaOcrS3Storage {

    private final ReceiptOcrProperties properties;
    private volatile S3Client s3Client;

    public LambdaOcrS3Storage(ReceiptOcrProperties properties) {
        this.properties = properties;
    }

    public StagedObject upload(byte[] imageBytes, String fileName, String contentType) {
        validateConfig();
        String bucket = properties.getLambdaS3Bucket().trim();
        String key = buildKey(fileName);
        PutObjectRequest.Builder request = PutObjectRequest.builder().bucket(bucket).key(key);
        if (contentType != null && !contentType.isBlank()) {
            request.contentType(contentType);
        }
        client().putObject(request.build(), RequestBody.fromBytes(imageBytes));
        return new StagedObject(bucket, key, "s3://" + bucket + "/" + key);
    }

    public void delete(StagedObject object) {
        if (object == null) {
            return;
        }
        client()
                .deleteObject(
                        DeleteObjectRequest.builder().bucket(object.bucket()).key(object.key()).build());
    }

    public void validateConfig() {
        if (isBlank(properties.getLambdaS3Bucket())) {
            throw new IllegalStateException(
                    "RECEIPT_OCR_LAMBDA_S3_BUCKET is required when receipt OCR image adapter is lambda");
        }
        if (isBlank(properties.getLambdaS3Region())) {
            throw new IllegalStateException(
                    "RECEIPT_OCR_LAMBDA_S3_REGION is required when receipt OCR image adapter is lambda");
        }
    }

    private S3Client client() {
        S3Client existing = s3Client;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (s3Client == null) {
                s3Client =
                        S3Client.builder().region(Region.of(properties.getLambdaS3Region().trim())).build();
            }
            return s3Client;
        }
    }

    private String buildKey(String fileName) {
        String prefix = normalizePrefix(properties.getLambdaS3Prefix());
        return prefix + "/" + UuidGenerator.nextUuid() + "-" + sanitizeFileName(fileName);
    }

    private String normalizePrefix(String prefix) {
        String value = isBlank(prefix) ? "receipt-ocr/lambda-staging" : prefix.trim();
        return value.replaceAll("^/+", "").replaceAll("/+$", "");
    }

    private String sanitizeFileName(String fileName) {
        if (isBlank(fileName)) {
            return "receipt-upload";
        }
        return fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public record StagedObject(String bucket, String key, String s3Uri) {}
}
