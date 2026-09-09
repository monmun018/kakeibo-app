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
}
