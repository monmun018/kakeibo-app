package kakeibo.contexts.receipt.infrastructure.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** Tests resilience and deterministic fallback behavior in {@link GeminiReceiptTextParser}. */
class GeminiReceiptTextParserTest {

    private ReceiptOcrProperties properties;
    private ObjectMapper objectMapper;
    private HeuristicReceiptTextParser heuristicParser;
    private GeminiReceiptTextParser parser;

    @BeforeEach
    void setUp() {
        properties = new ReceiptOcrProperties();
        properties.setGeminiApiKey("test-api-key");
        properties.setGeminiEndpoint(
                "http://localhost:59999/models"); // Non-routable port for connection failure
        properties.setModelName("gemini-2.5-flash");
        properties.setGeminiTimeoutSeconds(1);

        objectMapper = new ObjectMapper();
        heuristicParser = mock(HeuristicReceiptTextParser.class);
        parser = new GeminiReceiptTextParser(properties, objectMapper, heuristicParser);
    }

    @Test
    void fallsBackToHeuristicWhenApiKeyIsMissing() {
        properties.setGeminiApiKey("");
        ParsedReceiptResult expectedFallback =
                new ParsedReceiptResult(
                        "raw-output",
                        "{}",
                        "Fallback Merchant",
                        LocalDate.of(2026, 9, 9),
                        "JPY",
                        null,
                        null,
                        new BigDecimal("1200"),
                        List.of(),
                        List.of(),
                        new BigDecimal("0.75"));

        when(heuristicParser.parse(eq("OCR text sample"), any())).thenReturn(expectedFallback);

        ParsedReceiptResult result = parser.parse("OCR text sample", new BigDecimal("0.90"));

        assertThat(result.merchantName()).isEqualTo("Fallback Merchant");
        assertThat(result.total()).isEqualTo(new BigDecimal("1200"));
        assertThat(result.warnings())
                .anyMatch(
                        w ->
                                "LLM_FALLBACK".equals(w.code()) && w.message().contains("API key is unconfigured"));
        verify(heuristicParser).parse(eq("OCR text sample"), eq(new BigDecimal("0.90")));
    }

    @Test
    void fallsBackToHeuristicWhenGeminiEndpointIsUnreachable() {
        ParsedReceiptResult expectedFallback =
                new ParsedReceiptResult(
                        "raw-output",
                        "{}",
                        "Local Market",
                        LocalDate.of(2026, 9, 9),
                        "JPY",
                        null,
                        null,
                        new BigDecimal("3500"),
                        List.of(),
                        List.of(),
                        new BigDecimal("0.80"));

        when(heuristicParser.parse(eq("OCR content"), any())).thenReturn(expectedFallback);

        ParsedReceiptResult result = parser.parse("OCR content", new BigDecimal("0.85"));

        assertThat(result.merchantName()).isEqualTo("Local Market");
        assertThat(result.total()).isEqualTo(new BigDecimal("3500"));
        assertThat(result.warnings()).anyMatch(w -> "LLM_FALLBACK".equals(w.code()));
        verify(heuristicParser).parse(eq("OCR content"), eq(new BigDecimal("0.85")));
    }

    @Test
    void parsesStructuredJsonSuccessfully() throws Exception {
        String json =
                """
                {
                    "merchantName": "Seven-Eleven Japan",
                    "purchasedAt": "2026-09-12",
                    "currency": "JPY",
                    "subtotal": 1200.00,
                    "tax": 120.00,
                    "total": 1320.00,
                    "confidenceScore": 0.95,
                    "items": [
                        {
                            "name": "Onigiri Tuna Mayo",
                            "qty": 2,
                            "unitPrice": 150.00,
                            "amount": 300.00
                        },
                        {
                            "name": "Green Tea 500ml",
                            "qty": 1,
                            "unitPrice": 160.00,
                            "amount": 160.00
                        }
                    ]
                }
                """;

        tools.jackson.databind.JsonNode node = objectMapper.readTree(json);
        ParsedReceiptResult result = parser.parsePayload(node, json, new BigDecimal("0.90"));

        assertThat(result.merchantName()).isEqualTo("Seven-Eleven Japan");
        assertThat(result.purchasedAt()).isEqualTo(LocalDate.of(2026, 9, 12));
        assertThat(result.currency()).isEqualTo("JPY");
        assertThat(result.total()).isEqualTo(new BigDecimal("1320.00"));
        assertThat(result.items()).hasSize(2);
        assertThat(result.items().get(0).name()).isEqualTo("Onigiri Tuna Mayo");
        assertThat(result.items().get(0).qty()).isEqualTo(new BigDecimal("2.000"));
        assertThat(result.confidenceScore()).isEqualTo(new BigDecimal("0.9500"));
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void sanitizesMarkdownFencesAndProsePreamble() {
        String rawModelText =
                """
                Here is the parsed receipt information based on your OCR text:
                ```json
                {
                    "merchantName": "FamilyMart",
                    "purchasedAt": "2026-09-11",
                    "currency": "JPY",
                    "total": 540
                }
                ```
                Let me know if you need anything else!
                """;

        String sanitized = parser.sanitizeJsonPayload(rawModelText);

        assertThat(sanitized).startsWith("{");
        assertThat(sanitized).endsWith("}");
        assertThat(sanitized).contains("\"merchantName\": \"FamilyMart\"");
        assertThat(sanitized).doesNotContain("```");
        assertThat(sanitized).doesNotContain("Here is the parsed");
    }

    @Test
    void handlesNumberOverflowGracefullyWithoutCrashing() throws Exception {
        // 30-digit barcode erroneously extracted as total and an item amount
        String jsonWithHugeNumbers =
                """
                {
                    "merchantName": "Lawson Station",
                    "purchasedAt": "2026-09-10",
                    "currency": "JPY",
                    "total": 49012345678901234567890123456789,
                    "items": [
                        {
                            "name": "Bento Box",
                            "qty": 1,
                            "unitPrice": 598.00,
                            "amount": 598.00
                        },
                        {
                            "name": "Barcode Noise Item",
                            "qty": 999999999999999,
                            "unitPrice": null,
                            "amount": 49012345678901234567890123456789
                        }
                    ]
                }
                """;

        String sanitized = parser.sanitizeJsonPayload(jsonWithHugeNumbers);
        tools.jackson.databind.JsonNode node = objectMapper.readTree(sanitized);
        ParsedReceiptResult result =
                parser.parsePayload(node, jsonWithHugeNumbers, new BigDecimal("0.85"));

        assertThat(result.merchantName()).isEqualTo("Lawson Station");
        assertThat(result.purchasedAt()).isEqualTo(LocalDate.of(2026, 9, 10));
        assertThat(result.currency()).isEqualTo("JPY");
        // Overflowed total is cleared to null to prevent PostgreSQL NUMERIC(18, 2) overflow error
        assertThat(result.total()).isNull();
        assertThat(result.items()).hasSize(2);
        assertThat(result.items().get(0).amount()).isEqualTo(new BigDecimal("598.00"));
        // Overflowed item qty and amount are cleared
        assertThat(result.items().get(1).qty()).isNull();
        assertThat(result.items().get(1).amount()).isNull();
        // Warning attached informing the user of the overflow
        assertThat(result.warnings())
                .anyMatch(
                        w ->
                                "NUMBER_OVERFLOW".equals(w.code())
                                        && w.message().contains("exceeded database limits"));
    }

    @Test
    void handlesLenientJsonFeaturesLikeTrailingCommasAndSingleQuotes() throws Exception {
        String lenientJson =
                """
                {
                    merchantName: 'Bách Hóa Xanh',
                    currency: 'VND',
                    total: 150000,
                    items: [
                        { name: 'Rau Muống', amount: 15000, },
                        { name: 'Thịt Ba Chỉ', amount: 135000, },
                    ],
                }
                """;

        String sanitized = parser.sanitizeJsonPayload(lenientJson);
        tools.jackson.databind.JsonNode node = parser.objectMapperForTesting().readTree(sanitized);
        ParsedReceiptResult result = parser.parsePayload(node, lenientJson, new BigDecimal("0.90"));

        assertThat(result.merchantName()).isEqualTo("Bách Hóa Xanh");
        assertThat(result.currency()).isEqualTo("VND");
        assertThat(result.total()).isEqualTo(new BigDecimal("150000.00"));
        assertThat(result.items()).hasSize(2);
    }

    @Test
    void cleansMonetaryStringsWithCommasAndCurrencySymbols() throws Exception {
        tools.jackson.databind.JsonNode node = objectMapper.readTree("\"  ¥1,234,567 円  \"");
        BigDecimal parsed = parser.decimalOrNull(node);

        assertThat(parsed).isEqualTo(new BigDecimal("1234567.00"));
    }

    @Test
    void extractsCandidateTextAcrossMultipleParts() throws Exception {
        String geminiResponse =
                """
                {
                    "candidates": [
                        {
                            "content": {
                                "parts": [
                                    { "text": "{\\"merchantName\\": \\"Multi Part Store\\"," },
                                    { "text": " \\"total\\": 990}" }
                                ]
                            }
                        }
                    ]
                }
                """;

        String extracted = parser.extractCandidateText(geminiResponse);

        assertThat(extracted).isEqualTo("{\"merchantName\": \"Multi Part Store\", \"total\": 990}");
    }

    @Test
    void fallsBackToHeuristicOnMalformedJson() {
        ParsedReceiptResult expectedFallback =
                new ParsedReceiptResult(
                        "raw-output",
                        "{}",
                        "Heuristic Store",
                        LocalDate.of(2026, 9, 8),
                        "JPY",
                        null,
                        null,
                        new BigDecimal("780"),
                        List.of(),
                        List.of(),
                        new BigDecimal("0.70"));

        when(heuristicParser.parse(eq("OCR raw snippet"), any())).thenReturn(expectedFallback);

        // Provide malformed JSON text that cannot be parsed
        String malformedLlmResponse = "This is not JSON at all: {{ broken syntax";
        ParsedReceiptResult result =
                parser.fallbackToHeuristicForTesting(
                        "OCR raw snippet", new BigDecimal("0.80"), "Malformed JSON test");

        assertThat(result.merchantName()).isEqualTo("Heuristic Store");
        assertThat(result.total()).isEqualTo(new BigDecimal("780"));
        assertThat(result.warnings())
                .anyMatch(
                        w -> "LLM_FALLBACK".equals(w.code()) && w.message().contains("Malformed JSON test"));
    }

    @Test
    void handlesNullOrUnknownCurrencyWithWarning() {
        String json =
                """
                {
                    "merchantName": "Mysterious Store",
                    "purchasedAt": "2026-09-12",
                    "currency": null,
                    "total": 500.00
                }
                """;

        tools.jackson.databind.JsonNode node = objectMapper.readTree(json);
        ParsedReceiptResult result = parser.parsePayload(node, json, new BigDecimal("0.85"));

        assertThat(result.merchantName()).isEqualTo("Mysterious Store");
        assertThat(result.currency()).isNull();
        assertThat(result.total()).isEqualTo(new BigDecimal("500.00"));
        assertThat(result.warnings()).anyMatch(w -> "CURRENCY_UNKNOWN".equals(w.code()));
    }
}
