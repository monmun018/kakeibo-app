package kakeibo.contexts.receipt.infrastructure.ocr;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.awt.image.BufferedImage;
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
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import kakeibo.contexts.receipt.application.ReceiptProcessingException;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.EvidenceResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrAuditMetadata;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.StoredReceiptFile;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.WarningResult;
import kakeibo.contexts.receipt.infrastructure.ReceiptProcessingProgress;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Japanese Receipt Local OCR and Key Information Extraction processor (Task 7).
 *
 * <p>Communicates directly with the Python local receipt-ocr service under the {@code
 * jp-receipt-v1} profile contract (Schema v2). Invariant: This processor relies strictly on local
 * PP-OCR detection and CatBoost candidate rankers; it never calls external LLM/VLM cloud services
 * or secondary heuristic parsers.
 */
@Component
public class JpLocalOcrProcessor implements OcrProcessor {

    private static final Logger log = LoggerFactory.getLogger(JpLocalOcrProcessor.class);

    /** Standard rendering resolution in DPI for single-page PDF conversion. */
    private static final float PDF_RENDER_DPI = 200.0f;

    /** Default fallback URL for the local receipt-ocr FastAPI service. */
    private static final String DEFAULT_PROCESS_URL = "http://localhost:8000/process";

    /** Fixed profile identifier for Japanese receipt understanding. */
    public static final String JP_PROFILE = "jp-receipt-v1";

    /** Schema version produced by the Japanese KIE extraction pipeline. */
    public static final String SCHEMA_VERSION_2 = "2.0";

    /** Expected single-page receipt page number for canonical OCR ingress. */
    private static final int CANONICAL_PAGE_NUMBER = 1;

    /** Number of elements in normalized bounding box array [ymin, xmin, ymax, xmax]. */
    private static final int BOUNDING_BOX_COORDINATE_COUNT = 4;

    /** Index of ymin in box_1000 coordinate array. */
    private static final int INDEX_YMIN = 0;

    /** Index of xmin in box_1000 coordinate array. */
    private static final int INDEX_XMIN = 1;

    /** Index of ymax in box_1000 coordinate array. */
    private static final int INDEX_YMAX = 2;

    /** Index of xmax in box_1000 coordinate array. */
    private static final int INDEX_XMAX = 3;

    private final ReceiptObjectStoragePort objectStorage;
    private final ReceiptOcrProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    /**
     * Constructs the local Japanese receipt OCR processor.
     *
     * @param objectStorage storage adapter used to retrieve raw receipt binaries
     * @param properties configuration properties for OCR endpoints and timeouts
     * @param objectMapper JSON serializer for structured requests and responses
     */
    @org.springframework.beans.factory.annotation.Autowired
    public JpLocalOcrProcessor(
            ReceiptObjectStoragePort objectStorage,
            ReceiptOcrProperties properties,
            ObjectMapper objectMapper) {
        this.objectStorage = objectStorage;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient =
                HttpClient.newBuilder()
                        .version(Version.HTTP_1_1)
                        .connectTimeout(Duration.ofSeconds(properties.getLocalProcessTimeoutSeconds()))
                        .build();
    }

    /**
     * Constructs the processor with an injected HTTP client, primarily for unit testing.
     *
     * @param objectStorage storage adapter used to retrieve raw receipt binaries
     * @param properties configuration properties for OCR endpoints and timeouts
     * @param objectMapper JSON serializer for structured requests and responses
     * @param httpClient custom HTTP client
     */
    public JpLocalOcrProcessor(
            ReceiptObjectStoragePort objectStorage,
            ReceiptOcrProperties properties,
            ObjectMapper objectMapper,
            HttpClient httpClient) {
        this.objectStorage = objectStorage;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    @Override
    public boolean isSelfStructured() {
        return true;
    }

    @Override
    public OcrAuditMetadata auditMetadata(List<StoredReceiptFile> files) {
        return new OcrAuditMetadata("jp-local", "ppocr+catboost-kie");
    }

    @Override
    public OcrProcessingResult process(List<StoredReceiptFile> files) {
        // Step 1: Validate input presence
        if (files == null || files.isEmpty()) {
            throw new ReceiptProcessingException(
                    "No files provided for receipt processing",
                    ReceiptProcessingProgress.STAGE_OCR_DONE,
                    ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
        }

        // Step 2: Validate single-page document capability for jp-receipt-v1 profile
        if (files.size() > 1) {
            log.warn(
                    "Multi-file receipt upload (count={}) violates jp-receipt-v1 single-page capability",
                    files.size());
            return buildUnsupportedResult(
                    "MULTI_PAGE_UNSUPPORTED",
                    "Multi-page documents are not supported for jp-receipt-v1 (maxPages=1).",
                    "");
        }

        StoredReceiptFile file = files.get(0);
        byte[] fileBytes = objectStorage.read(file.objectKey());
        String contentType =
                file.contentType() == null ? "" : file.contentType().toLowerCase(Locale.ROOT);
        String fileName = file.fileName() == null ? "" : file.fileName().toLowerCase(Locale.ROOT);

        boolean unknownType = contentType.isBlank() || contentType.equals("application/octet-stream");

        // Step 3: Handle unsupported non-image text media
        if (contentType.startsWith("text/") || (unknownType && fileName.endsWith(".txt"))) {
            log.warn("Text file upload '{}' is unsupported by jp-receipt-v1 profile", file.fileName());
            return buildUnsupportedResult(
                    "UNSUPPORTED_CONTENT_TYPE",
                    "Text files are not supported by jp-receipt-v1 profile. Only JPEG and PNG images are"
                            + " supported.",
                    "");
        }

        // Step 4: Normalize media to image bytes (render page 1 if PDF)
        byte[] imageBytes;
        if (contentType.equals("application/pdf") || (unknownType && fileName.endsWith(".pdf"))) {
            try (PDDocument document = Loader.loadPDF(fileBytes)) {
                int pageCount = document.getNumberOfPages();
                if (pageCount > 1) {
                    log.warn("Multi-page PDF (pages={}) violates jp-receipt-v1 capability", pageCount);
                    return buildUnsupportedResult(
                            "MULTI_PAGE_UNSUPPORTED",
                            "Multi-page documents are not supported for jp-receipt-v1 (maxPages=1).",
                            "");
                }
                PDFRenderer renderer = new PDFRenderer(document);
                BufferedImage pageImage = renderer.renderImageWithDPI(0, PDF_RENDER_DPI);
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ImageIO.write(pageImage, "JPEG", baos);
                imageBytes = baos.toByteArray();
            } catch (IOException ex) {
                log.error("Failed to decode PDF for Japanese OCR: {}", ex.getMessage(), ex);
                throw new ReceiptProcessingException(
                        "Failed to decode PDF file for OCR: " + ex.getMessage(),
                        ReceiptProcessingProgress.STAGE_OCR_DONE,
                        ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
            }
        } else {
            imageBytes = fileBytes;
        }

        // Step 5: Execute remote call to FastAPI /process endpoint
        String endpointUrl = resolveProcessUrl();
        ProcessResponseV2 response = callProcessEndpoint(endpointUrl, imageBytes);

        // Step 6: Map structured Schema v2 result into domain OcrProcessingResult
        return mapProcessResponse(response, file.objectKey());
    }

    /**
     * Resolves the configured URL for the FastAPI receipt understanding endpoint.
     *
     * @return target endpoint URI string
     */
    private String resolveProcessUrl() {
        if (properties.getLocalProcessUrl() != null && !properties.getLocalProcessUrl().isBlank()) {
            return properties.getLocalProcessUrl().trim();
        }
        String adapterUrl = properties.getImageAdapterUrl();
        if (adapterUrl != null && !adapterUrl.isBlank()) {
            String trimmed = adapterUrl.trim();
            if (trimmed.endsWith("/ocr/image")) {
                return trimmed.substring(0, trimmed.length() - "/ocr/image".length()) + "/process";
            }
            if (trimmed.endsWith("/")) {
                return trimmed + "process";
            }
            return trimmed + "/process";
        }
        return DEFAULT_PROCESS_URL;
    }

    /**
     * Invokes the HTTP POST endpoint of the local OCR service with base64 payload.
     *
     * @param endpointUrl target URL
     * @param imageBytes normalized JPEG or PNG image bytes
     * @return parsed Schema v2 response
     */
    private ProcessResponseV2 callProcessEndpoint(String endpointUrl, byte[] imageBytes) {
        String base64Image = Base64.getEncoder().encodeToString(imageBytes);
        ProcessRequestV2 requestPayload =
                new ProcessRequestV2(base64Image, JP_PROFILE, "ppocr", CANONICAL_PAGE_NUMBER);

        byte[] requestBody;
        try {
            requestBody = objectMapper.writeValueAsBytes(requestPayload);
        } catch (JacksonException ex) {
            throw new ReceiptProcessingException(
                    "Failed to serialize JP OCR request payload: " + ex.getMessage(),
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        }

        HttpRequest request =
                HttpRequest.newBuilder()
                        .uri(URI.create(endpointUrl))
                        .version(Version.HTTP_1_1)
                        .timeout(Duration.ofSeconds(properties.getLocalProcessTimeoutSeconds()))
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(requestBody))
                        .build();

        try {
            HttpResponse<String> httpResponse =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (httpResponse.statusCode() >= 400) {
                log.warn(
                        "JP OCR service returned HTTP error status={} body={}",
                        httpResponse.statusCode(),
                        httpResponse.body());
                throw new ReceiptProcessingException(
                        "JP OCR service request failed with HTTP " + httpResponse.statusCode(),
                        ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                        ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
            }

            return objectMapper.readValue(httpResponse.body(), ProcessResponseV2.class);
        } catch (IOException ex) {
            log.warn("JP OCR service network request failed: {}", ex.getMessage(), ex);
            throw new ReceiptProcessingException(
                    "JP OCR service request failed: " + ex.getMessage(),
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ReceiptProcessingException(
                    "JP OCR service request was interrupted",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_OCR_REQUEST_FAILED);
        } catch (JacksonException ex) {
            log.warn("JP OCR service response parse failed: {}", ex.getMessage(), ex);
            throw new ReceiptProcessingException(
                    "JP OCR service response could not be parsed: " + ex.getMessage(),
                    ReceiptProcessingProgress.STAGE_OCR_RESPONSE_PARSING,
                    ReceiptProcessingProgress.ERROR_OCR_RESPONSE_PARSE_FAILED);
        }
    }

    /**
     * Translates the Schema v2 FastAPI response into an immutable OcrProcessingResult.
     *
     * @param response Schema v2 response payload
     * @param sourceObjectKey storage key of the receipt asset
     * @return normalized processing result
     */
    private OcrProcessingResult mapProcessResponse(
            ProcessResponseV2 response, String sourceObjectKey) {
        String status = response.extractionStatus() == null ? "OK" : response.extractionStatus();
        List<WarningResult> warnings = new ArrayList<>();

        if (response.warnings() != null) {
            for (String w : response.warnings()) {
                if (w != null && !w.isBlank()) {
                    warnings.add(new WarningResult("MODEL_WARNING", w));
                }
            }
        }

        // Add explicit domain warning codes for degraded or unsupported statuses
        if ("UNSUPPORTED_LOCALE".equals(status)) {
            warnings.add(
                    new WarningResult(
                            "UNSUPPORTED_LOCALE",
                            "Unsupported receipt locale or format. Manual input required."));
        } else if ("FAILED".equals(status)) {
            warnings.add(
                    new WarningResult(
                            "EXTRACTION_FAILED", "Receipt extraction failed. Manual input required."));
        } else if ("NEEDS_REVIEW".equals(status)) {
            warnings.add(
                    new WarningResult("NEEDS_REVIEW", "Low confidence extraction requires user review."));
        }

        Map<String, ExtractedFieldV2> fields =
                response.fields() == null ? Collections.emptyMap() : response.fields();

        String merchantName = extractStringValue(fields, "merchantName");
        LocalDate purchasedAt = extractDateValue(fields, "transactionDate");
        BigDecimal totalAmount = extractDecimalValue(fields, "totalAmount");
        String currency = extractCurrency(fields);

        // Grounding: Map field regionIds to normalized box coordinates
        List<EvidenceResult> evidence = extractEvidence(fields, response.regions(), sourceObjectKey);

        BigDecimal confidenceScore = computeAggregateConfidence(fields);

        String rawText = response.rawText() == null ? "" : response.rawText();

        // Preserve full extraction envelope including modelVersion and profile in structuredDataJson
        Map<String, Object> structuredData = new LinkedHashMap<>();
        structuredData.put("schemaVersion", SCHEMA_VERSION_2);
        structuredData.put("profile", response.profile() != null ? response.profile() : JP_PROFILE);
        if (response.modelVersion() != null) {
            structuredData.put("modelVersion", response.modelVersion());
        }
        structuredData.put("extractionStatus", status);
        structuredData.put("fields", fields);

        String parsedJson;
        try {
            parsedJson = objectMapper.writeValueAsString(structuredData);
        } catch (JacksonException ex) {
            parsedJson = "{}";
        }

        return new OcrProcessingResult(
                rawText,
                null,
                parsedJson,
                merchantName,
                purchasedAt,
                currency,
                null, // Subtotal: abstain in V1
                null, // Tax: abstain in V1
                totalAmount,
                List.of(), // Line items: abstain in V1
                warnings,
                confidenceScore,
                evidence,
                SCHEMA_VERSION_2);
    }

    /**
     * Extracts normalized bounding box evidence grounded to source document geometry.
     *
     * @param fields extracted field map
     * @param regions list of OCR regions with coordinate arrays
     * @param sourceObjectKey receipt asset storage key
     * @return list of grounded evidence items
     */
    private List<EvidenceResult> extractEvidence(
            Map<String, ExtractedFieldV2> fields, List<OcrRegionV2> regions, String sourceObjectKey) {
        if (fields.isEmpty() || regions == null || regions.isEmpty()) {
            return List.of();
        }

        Map<String, OcrRegionV2> regionById =
                regions.stream()
                        .filter(r -> r != null && r.resolveId() != null)
                        .collect(Collectors.toMap(OcrRegionV2::resolveId, r -> r, (first, second) -> first));

        List<EvidenceResult> results = new ArrayList<>();
        for (Map.Entry<String, ExtractedFieldV2> entry : fields.entrySet()) {
            String fieldPath = entry.getKey();
            ExtractedFieldV2 field = entry.getValue();
            if (field == null || field.regionIds() == null) {
                continue;
            }

            for (String regId : field.regionIds()) {
                OcrRegionV2 region = regionById.get(regId);
                if (region != null) {
                    Integer ymin = region.resolveYmin();
                    Integer xmin = region.resolveXmin();
                    Integer ymax = region.resolveYmax();
                    Integer xmax = region.resolveXmax();
                    if (ymin != null && xmin != null && ymax != null && xmax != null) {
                        int page =
                                region.page() != null && region.page() > 0 ? region.page() : CANONICAL_PAGE_NUMBER;
                        BigDecimal conf =
                                region.confidence() != null ? region.confidence() : field.confidence();

                        results.add(
                                new EvidenceResult(
                                        sourceObjectKey, fieldPath, page, ymin, xmin, ymax, xmax, region.text(), conf));
                    }
                }
            }
        }
        return results;
    }

    /**
     * Extracts a trimmed string value for a specific field name from the extraction map.
     *
     * @param fields extracted field map
     * @param fieldName key identifier of the desired field
     * @return trimmed string value or {@code null} if absent or blank
     */
    private String extractStringValue(Map<String, ExtractedFieldV2> fields, String fieldName) {
        ExtractedFieldV2 field = fields.get(fieldName);
        return field != null && field.value() != null && !field.value().isBlank()
                ? field.value().trim()
                : null;
    }

    /**
     * Extracts and validates an ISO 8601 calendar date for a specific field name.
     *
     * @param fields extracted field map
     * @param fieldName key identifier of the date field
     * @return parsed {@link LocalDate} or {@code null} if absent or unparseable
     */
    private LocalDate extractDateValue(Map<String, ExtractedFieldV2> fields, String fieldName) {
        String raw = extractStringValue(fields, fieldName);
        if (raw == null) {
            return null;
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException ex) {
            log.debug("Unparseable ISO date '{}' from field '{}': {}", raw, fieldName, ex.getMessage());
            return null;
        }
    }

    /**
     * Extracts and parses a decimal numeric monetary amount for a specific field name.
     *
     * @param fields extracted field map
     * @param fieldName key identifier of the amount field
     * @return parsed {@link BigDecimal} or {@code null} if absent or unparseable
     */
    private BigDecimal extractDecimalValue(Map<String, ExtractedFieldV2> fields, String fieldName) {
        String raw = extractStringValue(fields, fieldName);
        if (raw == null) {
            return null;
        }
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException ex) {
            log.debug("Unparseable decimal '{}' from field '{}': {}", raw, fieldName, ex.getMessage());
            return null;
        }
    }

    /**
     * Extracts currency code from fields map, defaulting to profile default JPY if absent.
     *
     * @param fields extracted field map
     * @return currency code string (default "JPY")
     */
    private String extractCurrency(Map<String, ExtractedFieldV2> fields) {
        ExtractedFieldV2 field = fields.get("currency");
        return field != null && field.value() != null && !field.value().isBlank()
                ? field.value().trim()
                : "JPY";
    }

    /**
     * Computes the mean confidence score across all predicted fields.
     *
     * @param fields extracted field map
     * @return average confidence score as a {@link BigDecimal} rounded to 4 decimal places
     */
    private BigDecimal computeAggregateConfidence(Map<String, ExtractedFieldV2> fields) {
        BigDecimal sum = BigDecimal.ZERO;
        int count = 0;
        for (ExtractedFieldV2 field : fields.values()) {
            if (field != null && field.confidence() != null) {
                sum = sum.add(field.confidence());
                count++;
            }
        }
        if (count == 0) {
            return BigDecimal.ZERO;
        }
        return sum.divide(BigDecimal.valueOf(count), 4, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Builds an empty {@link OcrProcessingResult} containing a specific error/warning code.
     *
     * @param code error code (e.g. UNSUPPORTED_LOCALE, MULTI_PAGE_UNSUPPORTED)
     * @param message human-readable explanation
     * @param rawText OCR raw text or empty string
     * @return standardized unsupported result
     */
    private OcrProcessingResult buildUnsupportedResult(String code, String message, String rawText) {
        return new OcrProcessingResult(
                rawText,
                null,
                "{}",
                null,
                null,
                "JPY",
                null,
                null,
                null,
                List.of(),
                List.of(new WarningResult(code, message)),
                BigDecimal.ZERO,
                List.of(),
                SCHEMA_VERSION_2);
    }

    /** Request payload sent to FastAPI {@code /process} endpoint (Schema v2). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ProcessRequestV2(String imageBase64, String profile, String engine, int pageNumber) {}

    /** Response payload received from FastAPI {@code /process} endpoint (Schema v2). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ProcessResponseV2(
            String schemaVersion,
            String profile,
            String extractionStatus,
            String modelVersion,
            Map<String, ExtractedFieldV2> fields,
            List<OcrRegionV2> regions,
            List<String> warnings,
            String rawText) {}

    /** Extracted field metadata in Schema v2 response. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ExtractedFieldV2(
            String value, String source, BigDecimal confidence, List<String> regionIds) {}

    /** Bounding box coordinates normalized to [0, 1000]. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record BoundingBoxV2(
            @JsonProperty("ymin") Integer ymin,
            @JsonProperty("xmin") Integer xmin,
            @JsonProperty("ymax") Integer ymax,
            @JsonProperty("xmax") Integer xmax) {}

    /** OCR token/box region geometry in Schema v2 response. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record OcrRegionV2(
            @JsonAlias({"regionId", "id"}) String id,
            Integer page,
            BoundingBoxV2 box,
            @JsonProperty("box_1000") List<Integer> box_1000,
            String text,
            BigDecimal confidence) {

        public String resolveId() {
            return id;
        }

        public Integer resolveYmin() {
            if (box != null && box.ymin() != null) {
                return box.ymin();
            }
            if (box_1000 != null && box_1000.size() == BOUNDING_BOX_COORDINATE_COUNT) {
                return box_1000.get(INDEX_YMIN);
            }
            return null;
        }

        public Integer resolveXmin() {
            if (box != null && box.xmin() != null) {
                return box.xmin();
            }
            if (box_1000 != null && box_1000.size() == BOUNDING_BOX_COORDINATE_COUNT) {
                return box_1000.get(INDEX_XMIN);
            }
            return null;
        }

        public Integer resolveYmax() {
            if (box != null && box.ymax() != null) {
                return box.ymax();
            }
            if (box_1000 != null && box_1000.size() == BOUNDING_BOX_COORDINATE_COUNT) {
                return box_1000.get(INDEX_YMAX);
            }
            return null;
        }

        public Integer resolveXmax() {
            if (box != null && box.xmax() != null) {
                return box.xmax();
            }
            if (box_1000 != null && box_1000.size() == BOUNDING_BOX_COORDINATE_COUNT) {
                return box_1000.get(INDEX_XMAX);
            }
            return null;
        }
    }
}
