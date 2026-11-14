package kakeibo.contexts.receipt.infrastructure.llm;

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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import kakeibo.contexts.receipt.application.ReceiptProcessingException;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.DraftItemResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.WarningResult;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.contexts.receipt.infrastructure.ReceiptProcessingProgress;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import kakeibo.sharedkernel.application.UnprocessableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Uses Gemini structured generation to turn OCR text into normalized receipt draft fields. */
@Component
public class GeminiReceiptTextParser implements ReceiptTextParser {

    private static final Logger log = LoggerFactory.getLogger(GeminiReceiptTextParser.class);

    /** Maximum monetary amount supported by PostgreSQL NUMERIC(18, 2) (16 integer digits). */
    static final BigDecimal MAX_SUPPORTED_AMOUNT = new BigDecimal("9999999999999999.99");

    /** Maximum item quantity supported by PostgreSQL NUMERIC(10, 3) (7 integer digits). */
    static final BigDecimal MAX_SUPPORTED_QTY = new BigDecimal("9999999.999");

    /** Default decimal scale for monetary amounts. */
    private static final int MONETARY_SCALE = 2;

    /** Default decimal scale for quantities. */
    private static final int QUANTITY_SCALE = 3;

    /** Maximum string length allowed by Jackson stream constraints (50 MB). */
    private static final int MAX_STREAM_STRING_LENGTH = 50_000_000;

    /** Maximum number token length allowed by Jackson stream constraints (10,000 chars). */
    private static final int MAX_STREAM_NUMBER_LENGTH = 10_000;

    private static final List<String> PRIORITY_KEYWORDS =
            List.of(
                    "total",
                    "subtotal",
                    "tax",
                    "date",
                    "合計",
                    "小計",
                    "税",
                    "支払",
                    "決済",
                    "¥",
                    "￥",
                    "$",
                    "usd",
                    "jpy",
                    "vnd",
                    "₫");

    private static final int MAX_REQUEST_ATTEMPTS =
            2; // Initial attempt + 1 retry for transient 503/429
    private static final long RETRY_BACKOFF_MS = 1000L; // 1 second delay between retry attempts

    private final ReceiptOcrProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final HeuristicReceiptTextParser heuristicParser;

    /**
     * Builds a bounded HTTP client from receipt parser configuration with heuristic fallback support.
     *
     * @param properties receipt OCR configuration properties
     * @param objectMapper JSON object mapper
     * @param heuristicParser fallback heuristic parser for resiliency against provider outages
     */
    public GeminiReceiptTextParser(
            ReceiptOcrProperties properties,
            ObjectMapper objectMapper,
            HeuristicReceiptTextParser heuristicParser) {
        this.properties = properties;
        this.objectMapper = createGeminiObjectMapper(objectMapper);
        this.heuristicParser = heuristicParser;
        this.httpClient =
                HttpClient.newBuilder()
                        .version(Version.HTTP_1_1)
                        .connectTimeout(Duration.ofSeconds(properties.getGeminiTimeoutSeconds()))
                        .build();
    }

    /**
     * Builds an ObjectMapper with resilient JSON parsing constraints and features for model outputs.
     */
    private static ObjectMapper createGeminiObjectMapper(ObjectMapper baseMapper) {
        JsonFactory factory =
                JsonFactory.builder()
                        .streamReadConstraints(
                                StreamReadConstraints.builder()
                                        .maxNumberLength(MAX_STREAM_NUMBER_LENGTH)
                                        .maxStringLength(MAX_STREAM_STRING_LENGTH)
                                        .build())
                        .enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
                        .enable(JsonReadFeature.ALLOW_SINGLE_QUOTES)
                        .enable(JsonReadFeature.ALLOW_UNQUOTED_PROPERTY_NAMES)
                        .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
                        .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS)
                        .build();
        return new ObjectMapper(factory);
    }

    @Override
    public ParsedReceiptResult parse(String rawText, BigDecimal ocrConfidenceScore) {
        if (rawText == null || rawText.isBlank()) {
            throw new ReceiptProcessingException(
                    "OCR text is empty",
                    ReceiptProcessingProgress.STAGE_OCR_DONE,
                    ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
        }

        // Step 1: Validate API key; fall back gracefully to heuristic parser if absent
        String apiKey = properties.getGeminiApiKey() == null ? "" : properties.getGeminiApiKey().trim();
        if (apiKey.isEmpty()) {
            log.warn("Gemini API key is missing for receipt parsing, falling back to heuristic parser");
            return fallbackToHeuristic(rawText, ocrConfidenceScore, "Gemini API key is unconfigured");
        }

        // Step 2: Prepare prompt and request specification
        String preparedText = prepareRawTextForModel(rawText);
        HttpRequest request;
        try {
            request =
                    HttpRequest.newBuilder()
                            .uri(buildUri(apiKey))
                            .version(Version.HTTP_1_1)
                            .timeout(Duration.ofSeconds(properties.getGeminiTimeoutSeconds()))
                            .header("Content-Type", "application/json")
                            .header("Accept", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(buildRequestBody(preparedText)))
                            .build();
        } catch (IllegalArgumentException ex) {
            log.warn("Invalid Gemini URI endpoint configuration: {}", ex.getMessage());
            return fallbackToHeuristic(
                    rawText, ocrConfidenceScore, "Invalid Gemini endpoint configuration");
        }

        // Step 3: Execute remote call with bounded retry for transient provider overload (503 / 429)
        HttpResponse<String> response = null;
        for (int attempt = 1; attempt <= MAX_REQUEST_ATTEMPTS; attempt++) {
            try {
                log.info(
                        "Calling Gemini receipt parser (attempt={}) model={} endpoint={} rawChars={} preparedChars={}",
                        attempt,
                        properties.getModelName(),
                        properties.getGeminiEndpoint(),
                        rawText.length(),
                        preparedText.length());
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 503 || response.statusCode() == 429) {
                    log.warn(
                            "Gemini returned transient status={} on attempt={}", response.statusCode(), attempt);
                    if (attempt < MAX_REQUEST_ATTEMPTS) {
                        Thread.sleep(RETRY_BACKOFF_MS);
                        continue;
                    }
                }
                break;
            } catch (IOException ex) {
                log.warn("Gemini connection error on attempt={}: {}", attempt, ex.getMessage());
                if (attempt < MAX_REQUEST_ATTEMPTS) {
                    try {
                        Thread.sleep(RETRY_BACKOFF_MS);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    continue;
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return fallbackToHeuristic(rawText, ocrConfidenceScore, "Gemini request was interrupted");
            }
        }

        // Step 4: Evaluate provider response status and fall back on non-2xx
        if (response == null || response.statusCode() >= 400) {
            int statusCode = response != null ? response.statusCode() : 0;
            String errorBody = response != null ? response.body() : "No response";
            log.warn(
                    "Gemini parsing failed with status={}, falling back to heuristic parser: {}",
                    statusCode,
                    errorBody);
            return fallbackToHeuristic(rawText, ocrConfidenceScore, "Gemini returned HTTP " + statusCode);
        }

        // Step 5: Parse and validate JSON structure from model candidates
        try {
            log.info(
                    "Gemini response received status={} bodyLength={}",
                    response.statusCode(),
                    response.body().length());
            String llmText = extractCandidateText(response.body());
            JsonNode payload = objectMapper.readTree(sanitizeJsonPayload(llmText));
            return parsePayload(payload, llmText, ocrConfidenceScore);
        } catch (Exception ex) {
            log.warn(
                    "Failed to parse Gemini response payload, falling back to heuristic parser: {}",
                    ex.getMessage());
            return fallbackToHeuristic(
                    rawText, ocrConfidenceScore, "Invalid Gemini JSON response: " + ex.getMessage());
        }
    }

    /**
     * Executes deterministic heuristic extraction as a fallback when Gemini is unavailable, appending
     * a diagnostic warning to the resulting receipt draft.
     */
    private ParsedReceiptResult fallbackToHeuristic(
            String rawText, BigDecimal ocrConfidenceScore, String reason) {
        log.info("Executing heuristic fallback parser for receipt text due to: {}", reason);
        ParsedReceiptResult heuristicResult = heuristicParser.parse(rawText, ocrConfidenceScore);
        List<WarningResult> warnings = new ArrayList<>(heuristicResult.warnings());
        warnings.add(
                new WarningResult(
                        "LLM_FALLBACK", "Extracted via deterministic heuristic fallback (" + reason + ")"));
        return new ParsedReceiptResult(
                heuristicResult.rawLlmOutput(),
                heuristicResult.parsedJson(),
                heuristicResult.merchantName(),
                heuristicResult.purchasedAt(),
                heuristicResult.currency(),
                heuristicResult.subtotal(),
                heuristicResult.tax(),
                heuristicResult.total(),
                heuristicResult.items(),
                warnings,
                heuristicResult.confidenceScore());
    }

    @Override
    public ParserAuditMetadata auditMetadata() {
        return new ParserAuditMetadata(
                "gemini", properties.getModelName(), properties.getPromptVersion());
    }

    private URI buildUri(String apiKey) {
        String base =
                properties.getGeminiEndpoint() == null
                        ? "https://generativelanguage.googleapis.com/v1beta/models"
                        : properties.getGeminiEndpoint().trim().replaceAll("/+$", "");
        String model =
                properties.getModelName() == null || properties.getModelName().isBlank()
                        ? "gemini-3.5-flash-lite"
                        : properties.getModelName().trim();
        String encodedKey = URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
        return URI.create(base + "/" + model + ":generateContent?key=" + encodedKey);
    }

    /** Preserves total/date lines and both ends of oversized OCR input before calling the model. */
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
        return prepared.substring(0, headChars)
                + "\n...\n"
                + prepared.substring(prepared.length() - tailChars);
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

    /** Builds the provider request with a strict response schema to constrain generated JSON. */
    private String buildRequestBody(String rawText) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        schema.put("required", List.of("merchantName", "items", "warnings"));
        schema.put(
                "properties",
                Map.of(
                        "merchantName", Map.of("type", "STRING", "nullable", true),
                        "purchasedAt", Map.of("type", "STRING", "nullable", true),
                        "currency", Map.of("type", "STRING", "nullable", true),
                        "subtotal", Map.of("type", "NUMBER", "nullable", true),
                        "tax", Map.of("type", "NUMBER", "nullable", true),
                        "total", Map.of("type", "NUMBER", "nullable", true),
                        "confidenceScore", Map.of("type", "NUMBER", "nullable", true),
                        "items",
                                Map.of(
                                        "type",
                                        "ARRAY",
                                        "items",
                                        Map.of(
                                                "type",
                                                "OBJECT",
                                                "properties",
                                                Map.of(
                                                        "name", Map.of("type", "STRING"),
                                                        "qty", Map.of("type", "NUMBER", "nullable", true),
                                                        "unitPrice", Map.of("type", "NUMBER", "nullable", true),
                                                        "amount", Map.of("type", "NUMBER", "nullable", true)))),
                        "warnings",
                                Map.of(
                                        "type",
                                        "ARRAY",
                                        "items",
                                        Map.of(
                                                "type",
                                                "OBJECT",
                                                "properties",
                                                Map.of(
                                                        "code", Map.of("type", "STRING"),
                                                        "message", Map.of("type", "STRING"))))));

        Map<String, Object> body =
                Map.of(
                        "contents",
                        List.of(Map.of("role", "user", "parts", List.of(Map.of("text", buildPrompt(rawText))))),
                        "generationConfig",
                        Map.of(
                                "temperature",
                                0.1,
                                "responseMimeType",
                                "application/json",
                                "responseSchema",
                                schema));
        return writeJson(body);
    }

    private String buildPrompt(String rawText) {
        return """
                                You are parsing OCR text from a receipt into strict JSON.
                                Return JSON only. Do not include markdown fences or prose.

                                Rules:
                                - Preserve monetary values exactly as seen when possible.
                                - Use ISO date format YYYY-MM-DD when a purchase date is confidently present (e.g. '2026年09月11日' -> '2026-09-11').
                                - Disambiguate loyalty reward points (P, pt, ポイント, ﾎﾟｲﾝﾄ, 术外) from monetary amounts (¥, ￥, 円, $). Reward points earned, used, or balances MUST NEVER be treated as the total amount or line item prices.
                                - Disambiguate tender and change (お預り, お預かり, 現金, お釣, おつり, 釣銭) from the total amount. Cash given by customer or change returned MUST NEVER be reported as total or subtotal.
                                - Recognize payment lines (e.g. iD, PayPay, クレジット, 交通系IC, 支払) to cross-verify the total amount when '合計' is distorted by OCR noise (e.g. '合言十').
                                - Clearly distinguish total (合計, お買上計, 支払総額) from subtotal (小計), tax (内消費税, 税), and quantity (数量, 点数).
                                - If a field is uncertain, return null and add a warning.
                                - Do not invent line items that are not visible in OCR text.
                                - currency should be one of JPY, USD, VND (or standard 3-letter currency code) when inferable from symbols (¥, ￥, 円, $, ₫) or text; if currency cannot be determined confidently, return null and add warning with code 'CURRENCY_UNKNOWN'. Never default to JPY when currency is missing.
                                - confidenceScore must be between 0 and 1.

                                OCR text:
                                """
                + rawText;
    }

    /** Extracts candidate text and rejects empty or structurally invalid responses. */
    String extractCandidateText(String responseBody) throws JacksonException {
        JsonNode root = objectMapper.readTree(responseBody);
        JsonNode candidates = root.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            throw new UnprocessableException("Gemini returned no candidates");
        }
        JsonNode parts = candidates.path(0).path("content").path("parts");
        if (!parts.isArray() || parts.isEmpty()) {
            throw new UnprocessableException("Gemini returned empty content");
        }
        StringBuilder textBuilder = new StringBuilder();
        for (JsonNode part : parts) {
            String partText = part.path("text").asString("");
            if (!partText.isBlank()) {
                textBuilder.append(partText);
            }
        }
        String text = textBuilder.toString().trim();
        if (text.isBlank()) {
            throw new UnprocessableException("Gemini returned empty JSON payload");
        }
        return text;
    }

    /** Maps validated provider JSON to the application parser result and normalized warnings. */
    ParsedReceiptResult parsePayload(
            JsonNode payload, String rawLlmOutput, BigDecimal ocrConfidenceScore) {
        boolean overflowDetected = false;
        List<DraftItemResult> items = new ArrayList<>();
        JsonNode itemsNode = payload.path("items");
        if (itemsNode.isArray()) {
            for (JsonNode item : itemsNode) {
                String name = textOrNull(item.get("name"));
                if (name == null || name.isBlank()) {
                    continue;
                }
                JsonNode qtyNode = item.get("qty");
                BigDecimal qty = decimalOrNull(qtyNode, MAX_SUPPORTED_QTY, QUANTITY_SCALE);
                if (qtyNode != null && !qtyNode.isNull() && qty == null) {
                    overflowDetected = true;
                }

                JsonNode unitPriceNode = item.get("unitPrice");
                BigDecimal unitPrice = decimalOrNull(unitPriceNode, MAX_SUPPORTED_AMOUNT, MONETARY_SCALE);
                if (unitPriceNode != null && !unitPriceNode.isNull() && unitPrice == null) {
                    overflowDetected = true;
                }

                JsonNode amountNode = item.get("amount");
                BigDecimal amount = decimalOrNull(amountNode, MAX_SUPPORTED_AMOUNT, MONETARY_SCALE);
                if (amountNode != null && !amountNode.isNull() && amount == null) {
                    overflowDetected = true;
                }

                items.add(new DraftItemResult(name, qty, unitPrice, amount));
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
        if (currency == null || currency.isBlank() || "UNKNOWN".equalsIgnoreCase(currency)) {
            currency = null;
            if (warnings.stream().noneMatch(w -> "CURRENCY_UNKNOWN".equalsIgnoreCase(w.code()))) {
                warnings.add(
                        new WarningResult(
                                "CURRENCY_UNKNOWN", "Currency could not be determined confidently from receipt"));
            }
        } else {
            currency = currency.toUpperCase(java.util.Locale.ROOT);
        }

        JsonNode subtotalNode = payload.get("subtotal");
        BigDecimal subtotal = decimalOrNull(subtotalNode, MAX_SUPPORTED_AMOUNT, MONETARY_SCALE);
        if (subtotalNode != null && !subtotalNode.isNull() && subtotal == null) {
            overflowDetected = true;
        }

        JsonNode taxNode = payload.get("tax");
        BigDecimal tax = decimalOrNull(taxNode, MAX_SUPPORTED_AMOUNT, MONETARY_SCALE);
        if (taxNode != null && !taxNode.isNull() && tax == null) {
            overflowDetected = true;
        }

        JsonNode totalNode = payload.get("total");
        BigDecimal total = decimalOrNull(totalNode, MAX_SUPPORTED_AMOUNT, MONETARY_SCALE);
        if (totalNode != null && !totalNode.isNull() && total == null) {
            overflowDetected = true;
        }

        if (overflowDetected) {
            warnings.add(
                    new WarningResult(
                            "NUMBER_OVERFLOW",
                            "One or more extracted numeric fields exceeded database limits and were omitted"));
        }

        BigDecimal confidence = decimalOrNull(payload.get("confidenceScore"), BigDecimal.ONE, 4);
        if (confidence == null) {
            confidence = deriveConfidence(ocrConfidenceScore, warnings, payload);
        } else {
            confidence =
                    confidence.max(BigDecimal.ZERO).min(BigDecimal.ONE).setScale(4, RoundingMode.HALF_UP);
        }

        String parsedJson = writeJson(objectMapper.convertValue(payload, Object.class));
        return new ParsedReceiptResult(
                rawLlmOutput,
                parsedJson,
                textOrNull(payload.get("merchantName")),
                localDateOrNull(payload.get("purchasedAt")),
                currency,
                subtotal,
                tax,
                total,
                items,
                warnings,
                confidence);
    }

    /** Derives bounded confidence from OCR confidence and the presence of critical parsed fields. */
    private BigDecimal deriveConfidence(
            BigDecimal ocrConfidenceScore, List<WarningResult> warnings, JsonNode payload) {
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
            score =
                    score.subtract(
                            new BigDecimal("0.05")
                                    .multiply(BigDecimal.valueOf(warnings.size()).min(BigDecimal.valueOf(3))));
        }
        return score.max(BigDecimal.ZERO).min(BigDecimal.ONE).setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * Sanitizes model output by stripping markdown fences and surrounding prose, extracting the
     * outermost JSON object.
     *
     * @param text raw candidate text from model
     * @return extracted JSON substring
     */
    String sanitizeJsonPayload(String text) {
        if (text == null) {
            return "{}";
        }
        String value = text.trim();
        // Step 1: Strip outer markdown code block if present anywhere
        int firstFence = value.indexOf("```");
        if (firstFence != -1) {
            int fenceContentStart = value.indexOf('\n', firstFence);
            int lastFence = value.lastIndexOf("```");
            if (fenceContentStart != -1 && lastFence > fenceContentStart) {
                value = value.substring(fenceContentStart + 1, lastFence).trim();
            }
        }
        // Step 2: Extract substring between outermost JSON braces to drop preamble/postscript prose
        int firstBrace = value.indexOf('{');
        int lastBrace = value.lastIndexOf('}');
        if (firstBrace != -1 && lastBrace > firstBrace) {
            value = value.substring(firstBrace, lastBrace + 1).trim();
        }
        return value;
    }

    private String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asString("").trim();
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

    /**
     * Safely parses a decimal value from a JSON node with scale and overflow limits.
     *
     * @param node JSON node representing a number or string
     * @param maxAllowed maximum allowed magnitude before treating as overflow
     * @param scale target decimal scale
     * @return normalized BigDecimal or null
     */
    BigDecimal decimalOrNull(JsonNode node, BigDecimal maxAllowed, int scale) {
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            BigDecimal val;
            if (node.isNumber()) {
                val = node.decimalValue();
            } else {
                String raw = node.asString("").trim();
                if (raw.isEmpty()) {
                    return null;
                }
                // Step 1: Clean currency symbols, commas, and trailing characters
                String cleaned = raw.replaceAll("[^0-9.-]", "");
                if (cleaned.isEmpty() || cleaned.equals("-") || cleaned.equals(".")) {
                    return null;
                }
                val = new BigDecimal(cleaned);
            }
            val = val.setScale(scale, RoundingMode.HALF_UP);
            // Step 2: Guard against number overflow beyond database precision
            if (maxAllowed != null && val.abs().compareTo(maxAllowed) > 0) {
                log.warn(
                        "Extracted numeric value exceeds database limits ({} > {}), omitting field",
                        val,
                        maxAllowed);
                return null;
            }
            return val;
        } catch (Exception ex) {
            log.warn("Failed to parse decimal value from node: {}", ex.getMessage());
            return null;
        }
    }

    BigDecimal decimalOrNull(JsonNode node) {
        return decimalOrNull(node, MAX_SUPPORTED_AMOUNT, MONETARY_SCALE);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize Gemini payload", ex);
        }
    }

    ObjectMapper objectMapperForTesting() {
        return this.objectMapper;
    }

    ParsedReceiptResult fallbackToHeuristicForTesting(
            String rawText, BigDecimal ocrConfidenceScore, String reason) {
        return fallbackToHeuristic(rawText, ocrConfidenceScore, reason);
    }
}
