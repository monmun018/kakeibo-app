package kakeibo.contexts.imports.mail.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import kakeibo.contexts.imports.mail.application.MailImportAiUnavailableException;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.CandidateSummary;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.CategoryOption;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.CategorySuggestion;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort.MerchantCategoryHint;
import kakeibo.platform.config.MailImportProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Unit tests for Gemini Decisions API request formatting, parsing, retries, and error mapping. */
class GeminiDecisionCategorySuggesterTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Test
    void buildsCompactChoiceRequestAndParsesCalibratedAnswers() throws IOException {
        AtomicReference<String> capturedBody = new AtomicReference<>();
        AtomicReference<String> capturedApiKey = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext(
                "/v1beta/decisions",
                exchange -> {
                    capturedApiKey.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
                    capturedBody.set(
                            new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    byte[] response =
                            """
                            {
                              "answers": {
                                "t1": {"type": "choice", "choice": "c0", "confidence": 0.94},
                                "t2": {"type": "choice", "choice": "other", "confidence": 0.81}
                              },
                              "usage": {"total_input_tokens": 120, "total_output_tokens": 0}
                            }
                            """
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, response.length);
                    exchange.getResponseBody().write(response);
                    exchange.close();
                });
        server.start();

        MailImportProperties properties = configuredProperties();
        GeminiDecisionCategorySuggester suggester =
                new GeminiDecisionCategorySuggester(properties, objectMapper);

        UUID candidate1 = UUID.randomUUID();
        UUID candidate2 = UUID.randomUUID();
        UUID foodId = UUID.randomUUID();
        UUID transportId = UUID.randomUUID();

        Map<UUID, CategorySuggestion> result =
                suggester.suggestCategories(
                        List.of(
                                new CandidateSummary(
                                        candidate1,
                                        "Sample Mart",
                                        new BigDecimal("650"),
                                        "JPY",
                                        LocalDate.of(2026, 11, 10),
                                        "iD",
                                        null),
                                new CandidateSummary(
                                        candidate2,
                                        "Mystery Vendor",
                                        new BigDecimal("3200"),
                                        "JPY",
                                        LocalDate.of(2026, 11, 11),
                                        "Mastercard",
                                        "Gift")),
                        List.of(
                                new CategoryOption(foodId, "Food"),
                                new CategoryOption(transportId, "Transport")),
                        List.of(new MerchantCategoryHint("Sample Mart", foodId, 5)));

        assertThat(capturedApiKey.get()).isEqualTo("test-gemini-key");
        JsonNode sent = objectMapper.readTree(capturedBody.get());
        assertThat(sent.path("model").asText()).isEqualTo("gemini-decision-2");
        assertThat(sent.path("input").asText()).contains("Sample Mart -> Food (5x)");
        assertThat(sent.path("input").asText()).contains("[T1] Sample Mart | 650 JPY");
        assertThat(sent.path("questions").path("t1").path("type").asText()).isEqualTo("choice");
        assertThat(sent.path("questions").path("t1").path("criteria").path("c0").asText())
                .isEqualTo("Food");
        assertThat(sent.path("questions").path("t1").path("criteria").has("other")).isTrue();

        assertThat(result).containsOnlyKeys(candidate1);
        assertThat(result.get(candidate1).categoryId()).isEqualTo(foodId);
        assertThat(result.get(candidate1).confidence()).isEqualTo(0.94d);
    }

    @Test
    void retriesOnceOnTransient503AndSucceeds() throws IOException {
        AtomicInteger attempts = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext(
                "/v1beta/decisions",
                exchange -> {
                    int attempt = attempts.incrementAndGet();
                    if (attempt == 1) {
                        exchange.sendResponseHeaders(503, -1);
                        exchange.close();
                        return;
                    }
                    byte[] response =
                            """
                            {"answers": {"t1": {"type": "choice", "choice": "c0", "confidence": 0.88}}}
                            """
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, response.length);
                    exchange.getResponseBody().write(response);
                    exchange.close();
                });
        server.start();

        GeminiDecisionCategorySuggester suggester =
                new GeminiDecisionCategorySuggester(configuredProperties(), objectMapper);
        UUID candidateId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();

        Map<UUID, CategorySuggestion> result =
                suggester.suggestCategories(
                        List.of(
                                new CandidateSummary(
                                        candidateId,
                                        "Sample Cafe",
                                        new BigDecimal("480"),
                                        "JPY",
                                        LocalDate.of(2026, 11, 12),
                                        "iD",
                                        null)),
                        List.of(new CategoryOption(categoryId, "Dining")),
                        List.of());

        assertThat(attempts.get()).isEqualTo(2);
        assertThat(result.get(candidateId)).isEqualTo(new CategorySuggestion(categoryId, 0.88d));
    }

    @Test
    void throwsUnavailableWhenApiKeyMissingOrDisabled() {
        MailImportProperties properties = new MailImportProperties();
        properties.getAiCategorization().setEnabled(true);
        properties.getAiCategorization().setGeminiApiKey("");

        GeminiDecisionCategorySuggester suggester =
                new GeminiDecisionCategorySuggester(properties, objectMapper);

        assertThatThrownBy(
                        () ->
                                suggester.suggestCategories(
                                        List.of(
                                                new CandidateSummary(
                                                        UUID.randomUUID(),
                                                        "Sample Shop",
                                                        new BigDecimal("500"),
                                                        "JPY",
                                                        LocalDate.of(2026, 11, 12),
                                                        "iD",
                                                        null)),
                                        List.of(new CategoryOption(UUID.randomUUID(), "Food")),
                                        List.of()))
                .isInstanceOf(MailImportAiUnavailableException.class);
    }

    private MailImportProperties configuredProperties() {
        MailImportProperties properties = new MailImportProperties();
        properties.getAiCategorization().setEnabled(true);
        properties.getAiCategorization().setGeminiApiKey("test-gemini-key");
        properties
                .getAiCategorization()
                .setGeminiEndpoint("http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta/decisions");
        properties.getAiCategorization().setGeminiModel("gemini-decision-2");
        return properties;
    }
}
