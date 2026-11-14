package kakeibo.contexts.receipt.infrastructure.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import javax.imageio.ImageIO;
import kakeibo.contexts.receipt.application.ReceiptProcessingException;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.EvidenceResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrAuditMetadata;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.StoredReceiptFile;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Unit test suite for {@link JpLocalOcrProcessor}.
 *
 * <p>Validates Schema v2 request/response mapping, single-page enforcement, PDF rendering, error
 * handling without remote fallback, and audit metadata attribution.
 */
class JpLocalOcrProcessorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("Audit metadata reports jp-local provider and ppocr+catboost-kie engine")
    void auditMetadataReportsJpLocalProviderAndEngine() {
        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        ReceiptObjectStoragePort storage = new InMemoryObjectStorage();
        JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);

        OcrAuditMetadata audit =
                processor.auditMetadata(List.of(new StoredReceiptFile("receipt.jpg", "image/jpeg", "k1")));

        assertThat(audit.provider()).isEqualTo("jp-local");
        assertThat(audit.engine()).isEqualTo("ppocr+catboost-kie");
    }

    @Test
    @DisplayName("Valid JP receipt maps Schema v2 response, bounding boxes, and default JPY currency")
    void validJpReceiptMapsSchemaV2ResponseAndEvidence() throws Exception {
        String responseJson =
                """
                {
                    "schemaVersion": "2.0",
                    "profile": "jp-receipt-v1",
                    "extractionStatus": "OK",
                    "modelVersion": "catboost-20260914",
                    "fields": {
                        "merchantName": {
                            "value": "セブン-イレブン 渋谷店",
                            "source": "local_model",
                            "confidence": 0.95,
                            "regionIds": ["reg_1"]
                        },
                        "transactionDate": {
                            "value": "2023-10-15",
                            "source": "local_model",
                            "confidence": 0.98,
                            "regionIds": ["reg_2"]
                        },
                        "totalAmount": {
                            "value": "1280",
                            "source": "local_model",
                            "confidence": 0.96,
                            "regionIds": ["reg_3"]
                        },
                        "currency": {
                            "value": "JPY",
                            "source": "profile_default",
                            "confidence": 1.0,
                            "regionIds": []
                        }
                    },
                    "regions": [
                        {
                            "id": "reg_1",
                            "page": 1,
                            "box": {"ymin": 100, "xmin": 200, "ymax": 150, "xmax": 600},
                            "text": "セブン-イレブン 渋谷店",
                            "confidence": 0.98
                        },
                        {
                            "id": "reg_2",
                            "page": 1,
                            "box": {"ymin": 200, "xmin": 200, "ymax": 230, "xmax": 500},
                            "text": "2023年10月15日",
                            "confidence": 0.99
                        },
                        {
                            "id": "reg_3",
                            "page": 1,
                            "box": {"ymin": 500, "xmin": 300, "ymax": 550, "xmax": 700},
                            "text": "合計 ¥1,280",
                            "confidence": 0.97
                        }
                    ],
                    "warnings": [],
                    "rawText": "セブン-イレブン 渋谷店\\n2023年10月15日\\n合計 ¥1,280"
                }
                """;

        CapturedRequest captured = new CapturedRequest();
        try (TestHttpServer server =
                TestHttpServer.start(
                        exchange -> {
                            captured.method = exchange.getRequestMethod();
                            captured.contentType = exchange.getRequestHeaders().getFirst("Content-Type");
                            captured.body =
                                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                            respond(exchange, 200, responseJson);
                        })) {

            ReceiptOcrProperties properties = new ReceiptOcrProperties();
            properties.setLocalProcessUrl(server.url());
            properties.setLocalProcessTimeoutSeconds(10);

            byte[] dummyImage = createDummyJpeg();
            InMemoryObjectStorage storage = new InMemoryObjectStorage();
            storage.put("receipt-obj-1", dummyImage);

            JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);
            StoredReceiptFile file = new StoredReceiptFile("receipt.jpg", "image/jpeg", "receipt-obj-1");

            OcrProcessingResult result = processor.process(List.of(file));

            // Verify HTTP request payload
            assertThat(captured.method).isEqualTo("POST");
            assertThat(captured.contentType).isEqualTo("application/json");
            JsonNode reqNode = objectMapper.readTree(captured.body);
            assertThat(reqNode.get("profile").asString()).isEqualTo("jp-receipt-v1");
            assertThat(reqNode.get("engine").asString()).isEqualTo("ppocr");
            assertThat(reqNode.get("pageNumber").asInt()).isEqualTo(1);
            assertThat(reqNode.get("imageBase64").asString()).isNotBlank();

            // Verify domain result mapping
            assertThat(result.schemaVersion()).isEqualTo("2.0");
            assertThat(result.merchantName()).isEqualTo("セブン-イレブン 渋谷店");
            assertThat(result.purchasedAt()).isEqualTo(LocalDate.of(2023, 10, 15));
            assertThat(result.total()).isEqualByComparingTo(new BigDecimal("1280"));
            assertThat(result.currency()).isEqualTo("JPY");
            assertThat(result.warnings()).isEmpty();
            assertThat(result.confidenceScore()).isGreaterThan(BigDecimal.valueOf(0.9));

            // Verify modelVersion and metadata preserved in structuredDataJson
            JsonNode parsedNode = objectMapper.readTree(result.parsedJson());
            assertThat(parsedNode.get("modelVersion").asString()).isEqualTo("catboost-20260914");
            assertThat(parsedNode.get("profile").asString()).isEqualTo("jp-receipt-v1");
            assertThat(parsedNode.get("schemaVersion").asString()).isEqualTo("2.0");
            assertThat(parsedNode.get("extractionStatus").asString()).isEqualTo("OK");

            // Verify evidence grounding
            assertThat(result.evidence()).hasSize(3);
            EvidenceResult evMerchant =
                    result.evidence().stream()
                            .filter(e -> "merchantName".equals(e.fieldPath()))
                            .findFirst()
                            .orElseThrow();
            assertThat(evMerchant.sourceObjectKey()).isEqualTo("receipt-obj-1");
            assertThat(evMerchant.pageNumber()).isEqualTo(1);
            assertThat(evMerchant.ymin()).isEqualTo(100);
            assertThat(evMerchant.xmin()).isEqualTo(200);
            assertThat(evMerchant.ymax()).isEqualTo(150);
            assertThat(evMerchant.xmax()).isEqualTo(600);
            assertThat(evMerchant.extractedText()).isEqualTo("セブン-イレブン 渋谷店");
        }
    }

    @Test
    @DisplayName("Backward compatibility: supports box_1000 coordinate array and regionId alias")
    void backwardCompatibilityBox1000AndRegionIdAlias() throws Exception {
        String responseJson =
                """
                {
                    "schemaVersion": "2.0",
                    "profile": "jp-receipt-v1",
                    "extractionStatus": "OK",
                    "modelVersion": "catboost-legacy",
                    "fields": {
                        "totalAmount": {
                            "value": "999",
                            "source": "local_model",
                            "confidence": 0.99,
                            "regionIds": ["legacy_reg"]
                        }
                    },
                    "regions": [
                        {
                            "regionId": "legacy_reg",
                            "page": 1,
                            "box_1000": [300, 400, 350, 600],
                            "text": "999円",
                            "confidence": 0.99
                        }
                    ],
                    "warnings": [],
                    "rawText": "999円"
                }
                """;

        try (TestHttpServer server =
                TestHttpServer.start(exchange -> respond(exchange, 200, responseJson))) {

            ReceiptOcrProperties properties = new ReceiptOcrProperties();
            properties.setLocalProcessUrl(server.url());
            InMemoryObjectStorage storage = new InMemoryObjectStorage();
            storage.put("obj-legacy", createDummyJpeg());

            JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);
            StoredReceiptFile file = new StoredReceiptFile("rec.jpg", "image/jpeg", "obj-legacy");

            OcrProcessingResult result = processor.process(List.of(file));

            assertThat(result.evidence()).hasSize(1);
            EvidenceResult ev = result.evidence().get(0);
            assertThat(ev.ymin()).isEqualTo(300);
            assertThat(ev.xmin()).isEqualTo(400);
            assertThat(ev.ymax()).isEqualTo(350);
            assertThat(ev.xmax()).isEqualTo(600);
        }
    }

    @Test
    @DisplayName("Multi-file receipt upload violates jp-receipt-v1 single-page capability")
    void multiFileReceiptReturnsUnsupportedResultWithoutNetworkCall() {
        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        properties.setLocalProcessUrl("http://unreachable-host:9999/process");
        InMemoryObjectStorage storage = new InMemoryObjectStorage();
        JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);

        List<StoredReceiptFile> files =
                List.of(
                        new StoredReceiptFile("page1.jpg", "image/jpeg", "k1"),
                        new StoredReceiptFile("page2.jpg", "image/jpeg", "k2"));

        OcrProcessingResult result = processor.process(files);

        assertThat(result.schemaVersion()).isEqualTo("2.0");
        assertThat(result.merchantName()).isNull();
        assertThat(result.total()).isNull();
        assertThat(result.warnings())
                .anySatisfy(
                        w -> {
                            assertThat(w.code()).isEqualTo("MULTI_PAGE_UNSUPPORTED");
                            assertThat(w.message()).contains("maxPages=1");
                        });
    }

    @Test
    @DisplayName("Multi-page PDF file returns MULTI_PAGE_UNSUPPORTED without calling service")
    void multiPagePdfReturnsUnsupportedResult() throws Exception {
        byte[] twoPagePdf = createPdfWithPages(2);
        InMemoryObjectStorage storage = new InMemoryObjectStorage();
        storage.put("pdf-key", twoPagePdf);

        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        properties.setLocalProcessUrl("http://unreachable-host:9999/process");
        JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);

        StoredReceiptFile file = new StoredReceiptFile("receipt.pdf", "application/pdf", "pdf-key");

        OcrProcessingResult result = processor.process(List.of(file));

        assertThat(result.schemaVersion()).isEqualTo("2.0");
        assertThat(result.warnings())
                .anySatisfy(
                        w -> {
                            assertThat(w.code()).isEqualTo("MULTI_PAGE_UNSUPPORTED");
                        });
    }

    @Test
    @DisplayName("Single-page PDF is rendered to image and processed successfully")
    void singlePagePdfRendersToImageAndCallsProcess() throws Exception {
        byte[] singlePagePdf = createPdfWithPages(1);
        InMemoryObjectStorage storage = new InMemoryObjectStorage();
        storage.put("single-pdf-key", singlePagePdf);

        String responseJson =
                """
                {
                    "schemaVersion": "2.0",
                    "profile": "jp-receipt-v1",
                    "extractionStatus": "OK",
                    "modelVersion": "catboost-20260914",
                    "fields": {
                        "merchantName": {"value": "ローソン", "source": "local_model", "confidence": 0.9},
                        "totalAmount": {"value": "500", "source": "local_model", "confidence": 0.9}
                    },
                    "regions": [],
                    "warnings": [],
                    "rawText": "ローソン 500円"
                }
                """;

        try (TestHttpServer server =
                TestHttpServer.start(exchange -> respond(exchange, 200, responseJson))) {

            ReceiptOcrProperties properties = new ReceiptOcrProperties();
            properties.setLocalProcessUrl(server.url());
            JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);

            StoredReceiptFile file =
                    new StoredReceiptFile("bill.pdf", "application/pdf", "single-pdf-key");
            OcrProcessingResult result = processor.process(List.of(file));

            assertThat(result.schemaVersion()).isEqualTo("2.0");
            assertThat(result.merchantName()).isEqualTo("ローソン");
            assertThat(result.total()).isEqualByComparingTo(new BigDecimal("500"));
            assertThat(result.currency()).isEqualTo("JPY");
        }
    }

    @Test
    @DisplayName("Unsupported text media returns UNSUPPORTED_CONTENT_TYPE warning")
    void unsupportedTextFileReturnsWarning() {
        InMemoryObjectStorage storage = new InMemoryObjectStorage();
        storage.put("text-key", "some raw text".getBytes(StandardCharsets.UTF_8));

        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        properties.setLocalProcessUrl("http://unreachable-host:9999/process");
        JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);

        StoredReceiptFile file = new StoredReceiptFile("note.txt", "text/plain", "text-key");
        OcrProcessingResult result = processor.process(List.of(file));

        assertThat(result.schemaVersion()).isEqualTo("2.0");
        assertThat(result.merchantName()).isNull();
        assertThat(result.warnings())
                .anySatisfy(
                        w -> {
                            assertThat(w.code()).isEqualTo("UNSUPPORTED_CONTENT_TYPE");
                        });
    }

    @Test
    @DisplayName(
            "FastAPI UNSUPPORTED_LOCALE response maps warning and abstains from predicting fields")
    void unsupportedLocaleMapsWarningAndAbstains() throws Exception {
        String unsupportedJson =
                """
                {
                    "schemaVersion": "2.0",
                    "profile": "jp-receipt-v1",
                    "extractionStatus": "UNSUPPORTED_LOCALE",
                    "modelVersion": "catboost-20260914",
                    "fields": {},
                    "regions": [],
                    "warnings": ["Unsupported locale vi-VN: Japanese receipts only."],
                    "rawText": "Hóa đơn thanh toán"
                }
                """;

        try (TestHttpServer server =
                TestHttpServer.start(exchange -> respond(exchange, 200, unsupportedJson))) {

            ReceiptOcrProperties properties = new ReceiptOcrProperties();
            properties.setLocalProcessUrl(server.url());
            InMemoryObjectStorage storage = new InMemoryObjectStorage();
            storage.put("vn-receipt", createDummyJpeg());

            JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);
            StoredReceiptFile file = new StoredReceiptFile("vn.jpg", "image/jpeg", "vn-receipt");

            OcrProcessingResult result = processor.process(List.of(file));

            assertThat(result.schemaVersion()).isEqualTo("2.0");
            assertThat(result.merchantName()).isNull();
            assertThat(result.total()).isNull();
            assertThat(result.purchasedAt()).isNull();
            assertThat(result.warnings())
                    .anySatisfy(w -> assertThat(w.code()).isEqualTo("UNSUPPORTED_LOCALE"))
                    .anySatisfy(w -> assertThat(w.code()).isEqualTo("MODEL_WARNING"));
        }
    }

    @Test
    @DisplayName("HTTP 500 from FastAPI service throws ReceiptProcessingException")
    void http500ThrowsReceiptProcessingException() throws Exception {
        try (TestHttpServer server =
                TestHttpServer.start(
                        exchange -> respond(exchange, 500, "{\"detail\":\"Internal Error\"}"))) {

            ReceiptOcrProperties properties = new ReceiptOcrProperties();
            properties.setLocalProcessUrl(server.url());
            InMemoryObjectStorage storage = new InMemoryObjectStorage();
            storage.put("err-receipt", createDummyJpeg());

            JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);
            StoredReceiptFile file = new StoredReceiptFile("error.jpg", "image/jpeg", "err-receipt");

            assertThatThrownBy(() -> processor.process(List.of(file)))
                    .isInstanceOf(ReceiptProcessingException.class)
                    .hasMessageContaining("HTTP 500");
        }
    }

    @Test
    @DisplayName("Empty file list throws ReceiptProcessingException")
    void emptyFileListThrowsException() {
        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        InMemoryObjectStorage storage = new InMemoryObjectStorage();
        JpLocalOcrProcessor processor = new JpLocalOcrProcessor(storage, properties, objectMapper);

        assertThatThrownBy(() -> processor.process(List.of()))
                .isInstanceOf(ReceiptProcessingException.class)
                .hasMessageContaining("No files provided");
    }

    // --- Helpers ---

    private static byte[] createDummyJpeg() throws IOException {
        BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 100, 100);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "JPEG", baos);
        return baos.toByteArray();
    }

    private static byte[] createPdfWithPages(int pageCount) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (int i = 0; i < pageCount; i++) {
                doc.addPage(new PDPage());
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static class InMemoryObjectStorage implements ReceiptObjectStoragePort {
        private final java.util.Map<String, byte[]> data = new java.util.HashMap<>();

        void put(String key, byte[] bytes) {
            data.put(key, bytes);
        }

        @Override
        public byte[] read(String objectKey) {
            byte[] bytes = data.get(objectKey);
            if (bytes == null) {
                throw new IllegalArgumentException("Object not found: " + objectKey);
            }
            return bytes;
        }

        @Override
        public String buildObjectKey(
                java.util.UUID userId, java.util.UUID receiptId, String fileId, String fileName) {
            return "receipts/" + userId + "/" + receiptId + "/" + fileId + "-" + fileName;
        }

        @Override
        public String buildOriginalObjectKey(
                java.util.UUID userId, java.util.UUID receiptId, String fileName) {
            return "receipts/" + userId + "/" + receiptId + "/original/" + fileName;
        }

        @Override
        public String buildPreviewObjectKey(java.util.UUID userId, java.util.UUID receiptId) {
            return "receipts/" + userId + "/" + receiptId + "/preview/thumb.jpg";
        }

        @Override
        public String buildRawPayloadKey(
                java.util.UUID userId, java.util.UUID receiptId, String fileName) {
            return "receipts/" + userId + "/" + receiptId + "/raw/" + fileName;
        }

        @Override
        public void write(String objectKey, byte[] data) {
            this.data.put(objectKey, data);
        }

        @Override
        public void writeString(String objectKey, String content) {
            this.data.put(objectKey, content.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public boolean exists(String objectKey) {
            return this.data.containsKey(objectKey);
        }

        @Override
        public void delete(String objectKey) {
            this.data.remove(objectKey);
        }

        @Override
        public String generatePresignedUploadUrl(
                String stagingKey, String mimeType, long sizeBytes, java.time.Duration expiry) {
            return "http://localhost/upload/" + stagingKey;
        }

        @Override
        public String verifyAndPromoteStagingObject(
                String stagingKey, String targetKey, String expectedMime, long expectedSize) {
            return "sha256";
        }
    }

    private static class CapturedRequest {
        String method;
        String contentType;
        String body;
    }

    private static class TestHttpServer implements AutoCloseable {
        private final HttpServer server;

        static TestHttpServer start(HttpHandler handler) throws IOException {
            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/process", handler);
            server.start();
            return new TestHttpServer(server);
        }

        private TestHttpServer(HttpServer server) {
            this.server = server;
        }

        String url() {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/process";
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
