package com.example.kakeibo.contexts.receipt.infrastructure.llm;

import com.example.kakeibo.api.error.UnprocessableException;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingException;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingProgress;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.DraftItemResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.WarningResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import com.example.kakeibo.contexts.receipt.infrastructure.llm.ReceiptTextParser.ParsedReceiptResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpClient.Version;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class GeminiReceiptTextParser implements ReceiptTextParser {

    private static final Logger log = LoggerFactory.getLogger(GeminiReceiptTextParser.class);
    private static final List<String> PRIORITY_KEYWORDS =
            List.of("total", "subtotal", "tax", "date", "合計", "小計", "税", "¥", "￥", "$", "usd", "jpy", "vnd", "₫");

    private final ReceiptOcrProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public GeminiReceiptTextParser(ReceiptOcrProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .version(Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(properties.getGeminiTimeoutSeconds()))
                .build();
    }

    @Override
    public ParsedReceiptResult parse(String rawText, BigDecimal ocrConfidenceScore) {
        if (rawText == null || rawText.isBlank()) {
            throw new ReceiptProcessingException(
                    "OCR text is empty",
                    ReceiptProcessingProgress.STAGE_OCR_DONE,
                    ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
        }

        String apiKey = properties.getGeminiApiKey() == null ? "" : properties.getGeminiApiKey().trim();
        if (apiKey.isEmpty()) {
            throw new ReceiptProcessingException(
                    "Gemini API key is missing for receipt parsing",
                    ReceiptProcessingProgress.STAGE_LLM_REQUESTING,
                    ReceiptProcessingProgress.ERROR_LLM_REQUEST_FAILED);
        }

        String preparedText = prepareRawTextForModel(rawText);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(buildUri(apiKey))
                .version(Version.HTTP_1_1)
                .timeout(Duration.ofSeconds(properties.getGeminiTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(buildRequestBody(preparedText)))
                .build();

        try {
            log.info(
                    "Calling Gemini receipt parser model={} endpoint={} rawChars={} preparedChars={}",
                    properties.getModelName(),
                    properties.getGeminiEndpoint(),
                    rawText.length(),
                    preparedText.length());
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                log.warn("Gemini returned error status={} body={}", response.statusCode(), response.body());
                throw new ReceiptProcessingException(
                        "Gemini request failed with status " + response.statusCode(),
                        ReceiptProcessingProgress.STAGE_LLM_REQUESTING,
                        ReceiptProcessingProgress.ERROR_LLM_REQUEST_FAILED);
            }
            log.info("Gemini response received status={} bodyLength={}", response.statusCode(), response.body().length());
            String llmText = extractCandidateText(response.body());
            JsonNode payload = objectMapper.readTree(sanitizeJsonPayload(llmText));
            return parsePayload(payload, llmText, ocrConfidenceScore);
        } catch (IOException ex) {
            throw new ReceiptProcessingException(
                    "Gemini response could not be parsed",
                    ReceiptProcessingProgress.STAGE_LLM_RESPONSE_PARSING,
                    ReceiptProcessingProgress.ERROR_LLM_RESPONSE_PARSE_FAILED);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ReceiptProcessingException(
                    "Gemini request was interrupted",
                    ReceiptProcessingProgress.STAGE_LLM_REQUESTING,
                    ReceiptProcessingProgress.ERROR_LLM_REQUEST_FAILED);
        } catch (IllegalArgumentException ex) {
            throw new ReceiptProcessingException(
                    "Gemini endpoint configuration is invalid",
                    ReceiptProcessingProgress.STAGE_LLM_REQUESTING,
                    ReceiptProcessingProgress.ERROR_LLM_REQUEST_FAILED);
        }
    }

    @Override
    public ParserAuditMetadata auditMetadata() {
        return new ParserAuditMetadata(
                "gemini",
                properties.getModelName(),
                properties.getPromptVersion());
    }

    private URI buildUri(String apiKey) {
        String base = properties.getGeminiEndpoint() == null
                ? "https://generativelanguage.googleapis.com/v1beta/models"
                : properties.getGeminiEndpoint().trim().replaceAll("/+$", "");
        String model = properties.getModelName() == null || properties.getModelName().isBlank()
                ? "gemini-2.5-flash"
                : properties.getModelName().trim();
        String encodedKey = URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
        return URI.create(base + "/" + model + ":generateContent?key=" + encodedKey);
    }

    private String prepareRawTextForModel(String rawText) {
        int maxChars = Math.max(1000, properties.getLlmMaxInputChars());
        String normalized = rawText.replace("\r", "");
        String[] rawLines = normalized.split("\n");
        LinkedHashSet<String> selected = new LinkedHashSet<>();

        for (String rawLine : rawLines) {
            String line = normalizeLine(rawLine);
            if (line == null || !containsPriorityKeyword(line)) {
                continue;
            }
            selected.add(line);
        }
        for (String rawLine : rawLines) {
            String line = normalizeLine(rawLine);
            if (line == null) {
                continue;
            }
            selected.add(line);
            if (selected.size() >= 120) {
                break;
            }
        }

        String prepared = String.join("\n", selected);
        if (prepared.length() <= maxChars) {
            return prepared;
        }

        int headChars = (int) (maxChars * 0.7);
        int tailChars = Math.max(0, maxChars - headChars - 5);
        if (tailChars <= 0) {
            return prepared.substring(0, maxChars);
        }
        return prepared.substring(0, headChars) + "\n...\n" + prepared.substring(prepared.length() - tailChars);
    }

    private String normalizeLine(String rawLine) {
        if (rawLine == null) {
            return null;
        }
        String line = rawLine.trim().replaceAll("\\s+", " ");
        return line.isEmpty() ? null : line;
    }

    private boolean containsPriorityKeyword(String line) {
        String lower = line.toLowerCase();
        return PRIORITY_KEYWORDS.stream().anyMatch(lower::contains);
    }

    private String buildRequestBody(String rawText) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        schema.put("required", List.of("merchantName", "currency", "items", "warnings"));
        schema.put("properties", Map.of(
                "merchantName", Map.of("type", "STRING", "nullable", true),
                "purchasedAt", Map.of("type", "STRING", "nullable", true),
                "currency", Map.of("type", "STRING"),
                "subtotal", Map.of("type", "NUMBER", "nullable", true),
                "tax", Map.of("type", "NUMBER", "nullable", true),
                "total", Map.of("type", "NUMBER", "nullable", true),
                "confidenceScore", Map.of("type", "NUMBER", "nullable", true),
                "items", Map.of(
                        "type", "ARRAY",
                        "items", Map.of(
                                "type", "OBJECT",
                                "properties", Map.of(
                                        "name", Map.of("type", "STRING"),
                                        "qty", Map.of("type", "NUMBER", "nullable", true),
                                        "unitPrice", Map.of("type", "NUMBER", "nullable", true),
                                        "amount", Map.of("type", "NUMBER", "nullable", true)))),
                "warnings", Map.of(
                        "type", "ARRAY",
                        "items", Map.of(
                                "type", "OBJECT",
                                "properties", Map.of(
                                        "code", Map.of("type", "STRING"),
                                        "message", Map.of("type", "STRING"))))));

        Map<String, Object> body = Map.of(
                "contents",
                List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", buildPrompt(rawText))))),
                "generationConfig",
                Map.of(
                        "temperature", 0.1,
                        "responseMimeType", "application/json",
                        "responseSchema", schema));
        return writeJson(body);
    }

    private String buildPrompt(String rawText) {
        return """
                You are parsing OCR text from a receipt into strict JSON.
                Return JSON only. Do not include markdown fences or prose.

                Rules:
                - Preserve monetary values exactly as seen when possible.
                - Use ISO date format YYYY-MM-DD when a purchase date is confidently present.
                - If a field is uncertain, return null and add a warning.
                - Do not invent line items that are not visible in OCR text.
                - currency should be one of JPY, USD, VND when inferable; otherwise default to JPY and add warning.
                - confidenceScore must be between 0 and 1.

                OCR text:
                """ + rawText;
    }

    private String extractCandidateText(String responseBody) throws JsonProcessingException {
        JsonNode root = objectMapper.readTree(responseBody);
        JsonNode candidates = root.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            throw new UnprocessableException("Gemini returned no candidates");
        }
        JsonNode parts = candidates.path(0).path("content").path("parts");
        if (!parts.isArray() || parts.isEmpty()) {
            throw new UnprocessableException("Gemini returned empty content");
        }
        String text = parts.path(0).path("text").asText("");
        if (text.isBlank()) {
            throw new UnprocessableException("Gemini returned empty JSON payload");
        }
        return text;
    }

    private ParsedReceiptResult parsePayload(JsonNode payload, String rawLlmOutput, BigDecimal ocrConfidenceScore) {
        List<DraftItemResult> items = new ArrayList<>();
        JsonNode itemsNode = payload.path("items");
        if (itemsNode.isArray()) {
            for (JsonNode item : itemsNode) {
                String name = textOrNull(item.get("name"));
                if (name == null || name.isBlank()) {
                    continue;
                }
                items.add(new DraftItemResult(
                        name,
                        decimalOrNull(item.get("qty")),
                        decimalOrNull(item.get("unitPrice")),
                        decimalOrNull(item.get("amount"))));
            }
        }

        List<WarningResult> warnings = new ArrayList<>();
        JsonNode warningsNode = payload.path("warnings");
        if (warningsNode.isArray()) {
            for (JsonNode warning : warningsNode) {
                String code = textOrNull(warning.get("code"));
                String message = textOrNull(warning.get("message"));
                if (code != null && message != null) {
                    warnings.add(new WarningResult(code, message));
                }
            }
        }

        String currency = textOrNull(payload.get("currency"));
        if (currency == null || currency.isBlank()) {
            currency = "JPY";
            warnings.add(new WarningResult("CURRENCY_DEFAULTED", "Currency was not provided by Gemini; defaulted to JPY"));
        }

        BigDecimal confidence = decimalOrNull(payload.get("confidenceScore"));
        if (confidence == null) {
            confidence = deriveConfidence(ocrConfidenceScore, warnings, payload);
        } else {
            confidence = confidence.max(BigDecimal.ZERO).min(BigDecimal.ONE).setScale(4, RoundingMode.HALF_UP);
        }

        String parsedJson = writeJson(objectMapper.convertValue(payload, Object.class));
        return new ParsedReceiptResult(
                rawLlmOutput,
                parsedJson,
                textOrNull(payload.get("merchantName")),
                localDateOrNull(payload.get("purchasedAt")),
                currency.toUpperCase(),
                decimalOrNull(payload.get("subtotal")),
                decimalOrNull(payload.get("tax")),
                decimalOrNull(payload.get("total")),
                items,
                warnings,
                confidence);
    }

    private BigDecimal deriveConfidence(BigDecimal ocrConfidenceScore, List<WarningResult> warnings, JsonNode payload) {
        BigDecimal score = ocrConfidenceScore == null ? new BigDecimal("0.50") : ocrConfidenceScore;
        if (textOrNull(payload.get("merchantName")) != null) {
            score = score.add(new BigDecimal("0.10"));
        }
        if (decimalOrNull(payload.get("total")) != null) {
            score = score.add(new BigDecimal("0.10"));
        }
        if (localDateOrNull(payload.get("purchasedAt")) != null) {
            score = score.add(new BigDecimal("0.10"));
        }
        if (!warnings.isEmpty()) {
            score = score.subtract(new BigDecimal("0.05")
                    .multiply(BigDecimal.valueOf(warnings.size()).min(BigDecimal.valueOf(3))));
        }
        return score.max(BigDecimal.ZERO).min(BigDecimal.ONE).setScale(4, RoundingMode.HALF_UP);
    }

    private String sanitizeJsonPayload(String text) {
        String value = text.trim();
        if (value.startsWith("```")) {
            int firstLine = value.indexOf('\n');
            int lastFence = value.lastIndexOf("```");
            if (firstLine > -1 && lastFence > firstLine) {
                value = value.substring(firstLine + 1, lastFence).trim();
            }
        }
        return value;
    }

    private String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText("").trim();
        return value.isEmpty() ? null : value;
    }

    private LocalDate localDateOrNull(JsonNode node) {
        String value = textOrNull(node);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (Exception ex) {
            return null;
        }
    }

    private BigDecimal decimalOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            return new BigDecimal(node.asText()).setScale(2, RoundingMode.HALF_UP);
        } catch (Exception ex) {
            return null;
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize Gemini payload", ex);
        }
    }
}
