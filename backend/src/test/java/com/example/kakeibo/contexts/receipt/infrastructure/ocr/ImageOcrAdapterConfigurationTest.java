package com.example.kakeibo.contexts.receipt.infrastructure.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class ImageOcrAdapterConfigurationTest {

    private final ImageOcrAdapterConfiguration configuration = new ImageOcrAdapterConfiguration();
    private final NoopImageOcrAdapter noopAdapter = new NoopImageOcrAdapter();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void selectsNoopAdapter() {
        ReceiptOcrProperties properties = properties("noop");
        RemoteImageOcrAdapter remoteAdapter = new RemoteImageOcrAdapter(properties, objectMapper);

        ImageOcrAdapter adapter = configuration.imageOcrAdapter(properties, noopAdapter, remoteAdapter);

        assertThat(adapter).isSameAs(noopAdapter);
    }

    @Test
    void selectsLambdaAdapterAsRemoteHttpAdapter() {
        ReceiptOcrProperties properties = properties("lambda");
        RemoteImageOcrAdapter remoteAdapter = new RemoteImageOcrAdapter(properties, objectMapper);

        ImageOcrAdapter adapter = configuration.imageOcrAdapter(properties, noopAdapter, remoteAdapter);

        assertThat(adapter).isSameAs(remoteAdapter);
        assertThat(adapter.auditMetadata().provider()).isEqualTo("aws-lambda");
        assertThat(adapter.auditMetadata().engine()).isEqualTo("lambda-http-image-ocr");
    }

    @Test
    void selectsSelfHostAdapterAsRemoteHttpAdapter() {
        ReceiptOcrProperties properties = properties("self-host");
        RemoteImageOcrAdapter remoteAdapter = new RemoteImageOcrAdapter(properties, objectMapper);

        ImageOcrAdapter adapter = configuration.imageOcrAdapter(properties, noopAdapter, remoteAdapter);

        assertThat(adapter).isSameAs(remoteAdapter);
        assertThat(adapter.auditMetadata().provider()).isEqualTo("self-host");
        assertThat(adapter.auditMetadata().engine()).isEqualTo("self-host-http-image-ocr");
    }

    @ParameterizedTest
    @MethodSource("unsupportedAdapters")
    void rejectsUnsupportedAdapter(String adapterName) {
        ReceiptOcrProperties properties = properties(adapterName);
        RemoteImageOcrAdapter remoteAdapter = new RemoteImageOcrAdapter(properties, objectMapper);

        assertThatThrownBy(() -> configuration.imageOcrAdapter(properties, noopAdapter, remoteAdapter))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unsupported receipt OCR image adapter: " + adapterName);
    }

    private static Stream<String> unsupportedAdapters() {
        return Stream.of("aws-sdk", "remote", "http", "paddleocr", "selfhost", "self_host");
    }

    private ReceiptOcrProperties properties(String adapter) {
        ReceiptOcrProperties properties = new ReceiptOcrProperties();
        properties.setImageAdapter(adapter);
        properties.setImageAdapterUrl("http://receipt-ocr:8000/ocr/image");
        return properties;
    }
}
