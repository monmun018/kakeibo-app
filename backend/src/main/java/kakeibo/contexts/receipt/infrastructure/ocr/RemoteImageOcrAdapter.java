package kakeibo.contexts.receipt.infrastructure.ocr;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpClient.Version;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import kakeibo.contexts.receipt.application.ReceiptProcessingException;
import kakeibo.contexts.receipt.infrastructure.ReceiptProcessingProgress;
import kakeibo.contexts.receipt.infrastructure.ocr.LambdaOcrS3Storage.StagedObject;
import kakeibo.platform.id.UuidGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Calls a configured remote image OCR service directly or through an S3-staged Lambda contract. */
@Component
public class RemoteImageOcrAdapter implements ImageOcrAdapter {

    private static final Logger log = LoggerFactory.getLogger(RemoteImageOcrAdapter.class);

    private final ReceiptOcrProperties properties;
    private final ObjectMapper objectMapper;
    private final LambdaOcrS3Storage lambdaS3Storage;
    private final HttpClient httpClient;

    /** Builds a bounded HTTP client and retains adapter-specific staging dependencies. */
    public RemoteImageOcrAdapter(
            ReceiptOcrProperties properties,
            ObjectMapper objectMapper,
            LambdaOcrS3Storage lambdaS3Storage) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.lambdaS3Storage = lambdaS3Storage;
        this.httpClient =
                HttpClient.newBuilder()
                        .version(Version.HTTP_1_1)
                        .connectTimeout(Duration.ofSeconds(properties.getImageAdapterTimeoutSeconds()))
                        .build();
    }

    @Override
    public ImageOcrAuditMetadata auditMetadata() {
        return switch (normalizedAdapter()) {
            case "lambda" -> new ImageOcrAuditMetadata("aws-lambda", "lambda-http-image-ocr");
            case "self-host" -> new ImageOcrAuditMetadata("self-host", "self-host-http-image-ocr");
            default -> new ImageOcrAuditMetadata("remote", "remote-http-image-ocr");
        };
    }

    private String normalizedAdapter() {
        return properties.getImageAdapter() == null
                ? "remote"
                : properties.getImageAdapter().trim().toLowerCase(Locale.ROOT);
    }

    @Override
    public ImageOcrResult recognize(byte[] imageBytes, String fileName, String contentType) {
        if ("lambda".equals(normalizedAdapter())) {
            return recognizeViaLambdaS3(imageBytes, fileName, contentType);
        }
        return recognizeViaMultipart(imageBytes, fileName, contentType);
    }

    /** Validates required S3/Lambda settings during startup when Lambda mode is selected. */
    public void validateLambdaConfig() {
        lambdaS3Storage.validateConfig();
    }

    /** Stages the image in S3, calls Lambda OCR and always attempts staging cleanup. */
    private ImageOcrResult recognizeViaLambdaS3(
            byte[] imageBytes, String fileName, String contentType) {
        StagedObject stagedObject = null;
        try {
            stagedObject = lambdaS3Storage.upload(imageBytes, fileName, contentType);
            byte[] requestBody =
                    objectMapper.writeValueAsBytes(
                            new LambdaS3ImageOcrRequest(
                                    stagedObject.s3Uri(),
                                    stagedObject.bucket(),
                                    stagedObject.key(),
                                    fileName,
                                    contentType));
            HttpRequest request =
                    HttpRequest.newBuilder()
                            .uri(URI.create(properties.getImageAdapterUrl()))
                            .version(Version.HTTP_1_1)
                            .timeout(Duration.ofSeconds(properties.getImageAdapterTimeoutSeconds()))
                            .header("Content-Type", "application/json")
                            .header("Accept", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofByteArray(requestBody))
                            .build();
            log.info(
                    "Calling Lambda OCR adapter url={} bucket={} key={} fileName={} contentType={} sizeBytes={}",
                    properties.getImageAdapterUrl(),
                    stagedObject.bucket(),
                    stagedObject.key(),
                    fileName,
                    contentType,
                    imageBytes.length);
            return sendRequest(request, fileName, contentType);
        } catch (IOException | JacksonException ex) {
            log.warn(
                    "Lambda OCR adapter request failed url={} fileName={} contentType={}",
                    properties.getImageAdapterUrl(),
                    fileName,
                    contentType,
                    ex);
            throw new ReceiptProcessingException(
                    "Image OCR service request failed",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ReceiptProcessingException(
                    "Image OCR service request was interrupted",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        } catch (IllegalArgumentException ex) {
            throw new ReceiptProcessingException(
                    "Image OCR service URL is invalid",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        } catch (ReceiptProcessingException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.warn("Lambda OCR adapter failed fileName={} contentType={}", fileName, contentType, ex);
            throw new ReceiptProcessingException(
                    "Image OCR service request failed",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        } finally {
            deleteQuietly(stagedObject);
        }
    }

    /** Calls the self-hosted/remote OCR endpoint using an in-memory multipart request. */
    private ImageOcrResult recognizeViaMultipart(
            byte[] imageBytes, String fileName, String contentType) {
        String boundary = "----KakeiboOcrBoundary" + UuidGenerator.nextUuid();
        byte[] requestBody = buildMultipartBody(boundary, imageBytes, fileName, contentType);

        HttpRequest request =
                HttpRequest.newBuilder()
                        .uri(URI.create(properties.getImageAdapterUrl()))
                        .version(Version.HTTP_1_1)
                        .timeout(Duration.ofSeconds(properties.getImageAdapterTimeoutSeconds()))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .header("Accept", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(requestBody))
                        .build();

        try {
            log.info(
                    "Calling remote OCR adapter url={} fileName={} contentType={} sizeBytes={}",
                    properties.getImageAdapterUrl(),
                    fileName,
                    contentType,
                    imageBytes.length);
            return sendRequest(request, fileName, contentType);
        } catch (IOException ex) {
            log.warn(
                    "Remote OCR adapter request failed url={} fileName={} contentType={}",
                    properties.getImageAdapterUrl(),
                    fileName,
                    contentType,
                    ex);
            throw new ReceiptProcessingException(
                    "Image OCR service request failed",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ReceiptProcessingException(
                    "Image OCR service request was interrupted",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        } catch (IllegalArgumentException ex) {
            throw new ReceiptProcessingException(
                    "Image OCR service URL is invalid",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        }
    }

    /** Enforces HTTP success and maps the remote JSON contract to the internal image result. */
    private ImageOcrResult sendRequest(HttpRequest request, String fileName, String contentType)
            throws IOException, InterruptedException {
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            log.warn(
                    "Remote OCR adapter returned error status={} fileName={} contentType={} body={}",
                    response.statusCode(),
                    fileName,
                    contentType,
                    response.body());
            throw new ReceiptProcessingException(
                    "Image OCR service request failed with status " + response.statusCode(),
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        }
        RemoteImageOcrResponse payload;
        try {
            log.info(
                    "Remote OCR adapter response received fileName={} contentType={} bodyLength={}",
                    fileName,
                    contentType,
                    response.body() == null ? 0 : response.body().length());
            payload = objectMapper.readValue(response.body(), RemoteImageOcrResponse.class);
        } catch (JacksonException ex) {
            log.warn(
                    "Remote OCR adapter response parse failed fileName={} contentType={} body={}",
                    fileName,
                    contentType,
                    abbreviate(response.body()),
                    ex);
            throw new ReceiptProcessingException(
                    "Image OCR service response could not be parsed",
                    ReceiptProcessingProgress.STAGE_OCR_RESPONSE_PARSING,
                    ReceiptProcessingProgress.ERROR_OCR_RESPONSE_PARSE_FAILED);
        }
        log.info(
                "Remote OCR adapter succeeded fileName={} contentType={} confidenceScore={} textLength={}",
                fileName,
                contentType,
                payload.confidenceScore(),
                payload.text() == null ? 0 : payload.text().length());
        return new ImageOcrResult(
                payload.text() == null ? "" : payload.text(),
                payload.confidenceScore() == null ? BigDecimal.ZERO : payload.confidenceScore(),
                payload.warnings() == null
                        ? List.of()
                        : payload.warnings().stream()
                                .map(it -> new ImageOcrWarning(it.code(), it.message()))
                                .toList(),
                payload.evidence() == null
                        ? List.of()
                        : payload.evidence().stream()
                                .filter(it -> it.boundingBox() != null)
                                .map(
                                        it -> {
                                            RemoteImageOcrBoundingBox box = it.boundingBox();
                                            return new ImageOcrEvidence(
                                                    it.fieldPath(),
                                                    it.pageNumber() == null ? 1 : it.pageNumber(),
                                                    box.ymin(),
                                                    box.xmin(),
                                                    box.ymax(),
                                                    box.xmax(),
                                                    it.extractedText(),
                                                    it.confidenceScore());
                                        })
                                .toList());
    }

    /** Prevents cleanup failure from masking the OCR result while retaining diagnostics. */
    private void deleteQuietly(StagedObject stagedObject) {
        if (stagedObject == null) {
            return;
        }
        try {
            lambdaS3Storage.delete(stagedObject);
        } catch (RuntimeException ex) {
            log.warn(
                    "Failed to delete Lambda OCR staging object bucket={} key={}",
                    stagedObject.bucket(),
                    stagedObject.key(),
                    ex);
        }
    }

    private String abbreviate(String body) {
        if (body == null || body.isBlank()) {
            return "<empty>";
        }
        String normalized = body.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= 1_000) {
            return normalized;
        }
        return normalized.substring(0, 1_000) + "...<truncated>";
    }

    /** Builds a standards-compatible multipart body while neutralizing quote injection in names. */
    private byte[] buildMultipartBody(
            String boundary, byte[] imageBytes, String fileName, String contentType) {
        String safeFileName = (fileName == null || fileName.isBlank()) ? "receipt-upload" : fileName;
        String safeContentType =
                (contentType == null || contentType.isBlank()) ? "application/octet-stream" : contentType;
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            output.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            output.write(
                    ("Content-Disposition: form-data; name=\"file\"; filename=\""
                                    + escapeQuotes(safeFileName)
                                    + "\"\r\n")
                            .getBytes(StandardCharsets.UTF_8));
            output.write(
                    ("Content-Type: " + safeContentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            output.write(imageBytes);
            output.write("\r\n".getBytes(StandardCharsets.UTF_8));
            output.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to build OCR multipart request", ex);
        }
    }

    private String escapeQuotes(String value) {
        return value.replace("\"", "");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RemoteImageOcrResponse(
            String text,
            BigDecimal confidenceScore,
            List<RemoteImageOcrWarning> warnings,
            List<RemoteImageOcrEvidence> evidence) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RemoteImageOcrWarning(String code, String message) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RemoteImageOcrEvidence(
            String fieldPath,
            Integer pageNumber,
            RemoteImageOcrBoundingBox boundingBox,
            String extractedText,
            BigDecimal confidenceScore) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RemoteImageOcrBoundingBox(Integer ymin, Integer xmin, Integer ymax, Integer xmax) {}

    record LambdaS3ImageOcrRequest(
            String s3Uri, String bucket, String key, String fileName, String contentType) {}
}
