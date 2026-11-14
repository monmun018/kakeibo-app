package kakeibo.contexts.receipt.infrastructure.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import kakeibo.contexts.receipt.application.ReceiptProcessingException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class RemoteImageOcrAdapterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void lambdaAdapterUploadsToS3SendsJsonReferenceAndDeletesObject() throws Exception {
        CapturingLambdaOcrS3Storage storage = new CapturingLambdaOcrS3Storage(lambdaProperties(""));
        CapturedRequest captured = new CapturedRequest();
        try (TestOcrServer server =
                TestOcrServer.start(
                        exchange -> {
                            captured.method = exchange.getRequestMethod();
                            captured.contentType = exchange.getRequestHeaders().getFirst("Content-Type");
                            captured.body =
                                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                            respond(exchange, 200, "{\"text\":\"ok\",\"confidenceScore\":0.91,\"warnings\":[]}");
                        })) {
            ReceiptOcrProperties properties = lambdaProperties(server.url());
            RemoteImageOcrAdapter adapter = new RemoteImageOcrAdapter(properties, objectMapper, storage);

            ImageOcrAdapter.ImageOcrResult result =
                    adapter.recognize("image".getBytes(StandardCharsets.UTF_8), "レシート.jpg", "image/jpeg");

            JsonNode payload = objectMapper.readTree(captured.body);
            assertThat(result.text()).isEqualTo("ok");
            assertThat(captured.method).isEqualTo("POST");
            assertThat(captured.contentType).isEqualTo("application/json");
            assertThat(payload.get("s3Uri").asString())
                    .isEqualTo("s3://receipt-ocr-staging/staged/key.jpg");
            assertThat(payload.get("bucket").asString()).isEqualTo("receipt-ocr-staging");
            assertThat(payload.get("key").asString()).isEqualTo("staged/key.jpg");
            assertThat(payload.get("fileName").asString()).isEqualTo("レシート.jpg");
            assertThat(payload.get("contentType").asString()).isEqualTo("image/jpeg");
            assertThat(storage.uploadCount).isEqualTo(1);
            assertThat(storage.deleteCount).isEqualTo(1);
        }
    }

    @Test
    void lambdaAdapterDeletesStagedObjectAfterHttpFailure() throws Exception {
        CapturingLambdaOcrS3Storage storage = new CapturingLambdaOcrS3Storage(lambdaProperties(""));
        try (TestOcrServer server =
                TestOcrServer.start(exchange -> respond(exchange, 500, "{\"detail\":\"failed\"}"))) {
            ReceiptOcrProperties properties = lambdaProperties(server.url());
            RemoteImageOcrAdapter adapter = new RemoteImageOcrAdapter(properties, objectMapper, storage);

            assertThatThrownBy(
                            () ->
                                    adapter.recognize(
                                            "image".getBytes(StandardCharsets.UTF_8), "receipt.jpg", "image/jpeg"))
                    .isInstanceOf(ReceiptProcessingException.class);

            assertThat(storage.uploadCount).isEqualTo(1);
            assertThat(storage.deleteCount).isEqualTo(1);
        }
    }

    @Test
    void selfHostAdapterUsesMultipartAndDoesNotTouchS3() throws Exception {
        CapturingLambdaOcrS3Storage storage = new CapturingLambdaOcrS3Storage(selfHostProperties(""));
        CapturedRequest captured = new CapturedRequest();
        try (TestOcrServer server =
                TestOcrServer.start(
                        exchange -> {
                            captured.contentType = exchange.getRequestHeaders().getFirst("Content-Type");
                            captured.body =
                                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
                            respond(exchange, 200, "{\"text\":\"ok\",\"confidenceScore\":0.8,\"warnings\":[]}");
                        })) {
            ReceiptOcrProperties properties = selfHostProperties(server.url());
            RemoteImageOcrAdapter adapter = new RemoteImageOcrAdapter(properties, objectMapper, storage);

            adapter.recognize("image".getBytes(StandardCharsets.UTF_8), "receipt.jpg", "image/jpeg");

            assertThat(captured.contentType).startsWith("multipart/form-data; boundary=");
            assertThat(captured.body).contains("name=\"file\"; filename=\"receipt.jpg\"");
            assertThat(captured.body).contains("Content-Type: image/jpeg");
            assertThat(storage.uploadCount).isZero();
            assertThat(storage.deleteCount).isZero();
        }
    }

    @Test
    void mapsPageEvidenceFromRemoteResponse() throws Exception {
        CapturingLambdaOcrS3Storage storage = new CapturingLambdaOcrS3Storage(selfHostProperties(""));
        try (TestOcrServer server =
                TestOcrServer.start(
                        exchange ->
                                respond(
                                        exchange,
                                        200,
                                        "{\"text\":\"TOTAL 1280\",\"confidenceScore\":0.91,"
                                                + "\"warnings\":[],\"evidence\":[{"
                                                + "\"fieldPath\":\"totalAmount\",\"pageNumber\":2,"
                                                + "\"boundingBox\":{\"ymin\":100,\"xmin\":200,\"ymax\":180,\"xmax\":700},"
                                                + "\"extractedText\":\"TOTAL 1280\",\"confidenceScore\":0.91}]}"))) {
            RemoteImageOcrAdapter adapter =
                    new RemoteImageOcrAdapter(selfHostProperties(server.url()), objectMapper, storage);

            ImageOcrAdapter.ImageOcrResult result =
                    adapter.recognize("image".getBytes(StandardCharsets.UTF_8), "receipt.jpg", "image/jpeg");

            assertThat(result.evidence())
                    .singleElement()
                    .satisfies(
                            evidence -> {
                                assertThat(evidence.fieldPath()).isEqualTo("totalAmount");
                                assertThat(evidence.pageNumber()).isEqualTo(2);
                                assertThat(evidence.ymax()).isEqualTo(180);
                            });
        }
    }

    private ReceiptOcrProperties lambdaProperties(String url) {
        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        properties.setImageAdapter("lambda");
        properties.setImageAdapterUrl(url);
        properties.setLambdaS3Bucket("receipt-ocr-staging");
        properties.setLambdaS3Region("ap-northeast-1");
        return properties;
    }

    private ReceiptOcrProperties selfHostProperties(String url) {
        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        properties.setImageAdapter("self-host");
        properties.setImageAdapterUrl(url);
        return properties;
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static class CapturingLambdaOcrS3Storage extends LambdaOcrS3Storage {
        int uploadCount;
        int deleteCount;

        CapturingLambdaOcrS3Storage(ReceiptOcrProperties properties) {
            super(properties);
        }

        @Override
        public StagedObject upload(byte[] imageBytes, String fileName, String contentType) {
            uploadCount++;
            return new StagedObject(
                    "receipt-ocr-staging", "staged/key.jpg", "s3://receipt-ocr-staging/staged/key.jpg");
        }

        @Override
        public void delete(StagedObject object) {
            deleteCount++;
        }
    }

    private static class CapturedRequest {
        String method;
        String contentType;
        String body;
    }

    private static class TestOcrServer implements AutoCloseable {
        private final HttpServer server;

        static TestOcrServer start(HttpHandler handler) throws IOException {
            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/ocr/image", handler);
            server.start();
            return new TestOcrServer(server);
        }

        private TestOcrServer(HttpServer server) {
            this.server = server;
        }

        String url() {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/ocr/image";
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
