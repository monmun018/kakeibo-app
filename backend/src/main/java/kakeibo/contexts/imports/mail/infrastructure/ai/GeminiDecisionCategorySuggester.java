package kakeibo.contexts.imports.mail.infrastructure.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailImportAiUnavailableException;
import kakeibo.contexts.imports.mail.application.port.MailCategorySuggestionPort;
import kakeibo.platform.config.MailImportProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Calls the Gemini Decisions API (v1beta/decisions) to classify mail candidates in one batch. */
@Component
public class GeminiDecisionCategorySuggester implements MailCategorySuggestionPort {
    private static final Logger log =
            LoggerFactory.getLogger(GeminiDecisionCategorySuggester.class);
    private static final int MAX_ATTEMPTS = 2;
    private static final int MAX_CATEGORIES_WITH_OTHER = 254;
    private static final String OTHER_OPTION_KEY = "other";
    private static final String OTHER_OPTION_DESCRIPTION =
            "Cannot determine or none of the above fits";

    private final MailImportProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    /** Creates the Spring-managed Decisions API adapter using configured HTTP timeouts. */
    @Autowired
    public GeminiDecisionCategorySuggester(
            MailImportProperties properties, ObjectMapper objectMapper) {
        this(
                properties,
                objectMapper,
                HttpClient.newBuilder()
                        .connectTimeout(
                                Duration.ofSeconds(
                                        properties.getAiCategorization().getTimeoutSeconds()))
                        .build());
    }

    GeminiDecisionCategorySuggester(
            MailImportProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    @Override
    public Map<UUID, CategorySuggestion> suggestCategories(
            List<CandidateSummary> candidates,
            List<CategoryOption> categories,
            List<MerchantCategoryHint> historyHints) {
        MailImportProperties.AiCategorization config = properties.getAiCategorization();
        if (!config.isEnabled()) {
            throw new MailImportAiUnavailableException(
                    "AI category suggestion is disabled in configuration");
        }
        String apiKey = config.getGeminiApiKey().trim();
        if (apiKey.isEmpty()) {
            throw new MailImportAiUnavailableException(
                    "Gemini API key is not configured for Mail Import AI categorization");
        }
        if (candidates.isEmpty() || categories.isEmpty()) {
            return Map.of();
        }

        // Step 1: Build compact short option keys (c0..cN + other) to minimize input tokens
        List<CategoryOption> boundedCategories =
                categories.size() > MAX_CATEGORIES_WITH_OTHER
                        ? categories.subList(0, MAX_CATEGORIES_WITH_OTHER)
                        : categories;
        Map<String, String> criteria = new LinkedHashMap<>();
        Map<String, UUID> keyToCategoryId = new HashMap<>();
        Map<UUID, String> categoryLabelById = new HashMap<>();
        for (int i = 0; i < boundedCategories.size(); i++) {
            CategoryOption category = boundedCategories.get(i);
            String key = "c" + i;
            criteria.put(key, category.label());
            keyToCategoryId.put(key, category.id());
            categoryLabelById.put(category.id(), category.label());
        }
        criteria.put(OTHER_OPTION_KEY, OTHER_OPTION_DESCRIPTION);

        // Step 2: Build shared input text (user history hints + parsed transactions) and choice questions
        String sharedInput = buildSharedInput(candidates, historyHints, categoryLabelById);
        Map<String, Object> questions = new LinkedHashMap<>();
        Map<String, UUID> questionKeyToCandidateId = new LinkedHashMap<>();
        for (int i = 0; i < candidates.size(); i++) {
            CandidateSummary candidate = candidates.get(i);
            int index = i + 1;
            String qKey = "t" + index;
            questionKeyToCandidateId.put(qKey, candidate.id());
            Map<String, Object> question = new LinkedHashMap<>();
            question.put("type", "choice");
            question.put(
                    "instructions",
                    "Pick the user's expense category for [T%d] (%s, %s %s)."
                            .formatted(
                                    index,
                                    safeText(candidate.merchant()),
                                    candidate.amount(),
                                    safeText(candidate.currency())));
            question.put("criteria", criteria);
            questions.put(qKey, question);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", config.getGeminiModel());
        payload.put("input", sharedInput);
        payload.put("questions", questions);

        // Step 3: Execute POST /v1beta/decisions with single retry on transient failure
        String responseBody = sendRequest(payload, apiKey, config);

        // Step 4: Parse calibrated choice answers back into candidate suggestions
        return parseResponse(responseBody, questionKeyToCandidateId, keyToCategoryId);
    }

    private String buildSharedInput(
            List<CandidateSummary> candidates,
            List<MerchantCategoryHint> historyHints,
            Map<UUID, String> categoryLabelById) {
        StringBuilder builder = new StringBuilder();
        if (historyHints != null && !historyHints.isEmpty()) {
            boolean wroteHeader = false;
            for (MerchantCategoryHint hint : historyHints) {
                String label = categoryLabelById.get(hint.categoryId());
                if (label == null || hint.merchant() == null || hint.merchant().isBlank()) {
                    continue;
                }
                if (!wroteHeader) {
                    builder.append("User's past merchant-to-category preferences:\n");
                    wroteHeader = true;
                }
                builder.append("- ")
                        .append(safeText(hint.merchant()))
                        .append(" -> ")
                        .append(label)
                        .append(" (")
                        .append(hint.matchCount())
                        .append("x)\n");
            }
            if (wroteHeader) {
                builder.append('\n');
            }
        }
        builder.append("Transactions to classify:\n");
        for (int i = 0; i < candidates.size(); i++) {
            CandidateSummary candidate = candidates.get(i);
            builder.append("[T")
                    .append(i + 1)
                    .append("] ")
                    .append(safeText(candidate.merchant()))
                    .append(" | ")
                    .append(candidate.amount())
                    .append(' ')
                    .append(safeText(candidate.currency()))
                    .append(" | ")
                    .append(candidate.transactionDate());
            if (candidate.paymentMethod() != null && !candidate.paymentMethod().isBlank()) {
                builder.append(" | ").append(safeText(candidate.paymentMethod()));
            }
            if (candidate.note() != null && !candidate.note().isBlank()) {
                builder.append(" | ").append(safeText(candidate.note()));
            }
            builder.append('\n');
        }
        return builder.toString();
    }

    private String sendRequest(
            Map<String, Object> payload,
            String apiKey,
            MailImportProperties.AiCategorization config) {
        URI endpoint;
        try {
            endpoint = URI.create(config.getGeminiEndpoint());
        } catch (IllegalArgumentException ex) {
            throw new MailImportAiUnavailableException("Invalid Gemini Decisions endpoint URI", ex);
        }

        String requestBody;
        try {
            requestBody = objectMapper.writeValueAsString(payload);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize Gemini Decisions payload", ex);
        }

        HttpRequest request =
                HttpRequest.newBuilder(endpoint)
                        .timeout(Duration.ofSeconds(config.getTimeoutSeconds()))
                        .header("Content-Type", "application/json")
                        .header("x-goog-api-key", apiKey)
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                        .build();

        HttpResponse<String> lastResponse = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                HttpResponse<String> response =
                        httpClient.send(
                                request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                lastResponse = response;
                int status = response.statusCode();
                if (status >= 200 && status < 300) {
                    return response.body();
                }
                if (attempt < MAX_ATTEMPTS && (status == 429 || status >= 500)) {
                    log.warn(
                            "Gemini Decisions API returned transient status={} on attempt={}",
                            status,
                            attempt);
                    continue;
                }
                log.warn("Gemini Decisions API failed with status={}", status);
                throw new MailImportAiUnavailableException(
                        "Gemini Decisions API returned HTTP " + status);
            } catch (IOException ex) {
                log.warn(
                        "Gemini Decisions API I/O error on attempt={}: {}",
                        attempt,
                        ex.getMessage());
                if (attempt >= MAX_ATTEMPTS) {
                    throw new MailImportAiUnavailableException(
                            "Failed to reach Gemini Decisions API", ex);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new MailImportAiUnavailableException(
                        "Gemini Decisions API request interrupted", ex);
            }
        }
        int status = lastResponse == null ? 0 : lastResponse.statusCode();
        throw new MailImportAiUnavailableException("Gemini Decisions API failed with HTTP " + status);
    }

    private Map<UUID, CategorySuggestion> parseResponse(
            String responseBody,
            Map<String, UUID> questionKeyToCandidateId,
            Map<String, UUID> keyToCategoryId) {
        JsonNode root;
        try {
            root = objectMapper.readTree(responseBody);
        } catch (JacksonException ex) {
            throw new MailImportAiUnavailableException("Invalid Gemini Decisions JSON response", ex);
        }
        JsonNode answers = root.path("answers");
        if (!answers.isObject()) {
            throw new MailImportAiUnavailableException(
                    "Gemini Decisions response missing answers object");
        }
        Map<UUID, CategorySuggestion> results = new LinkedHashMap<>();
        for (Map.Entry<String, UUID> entry : questionKeyToCandidateId.entrySet()) {
            JsonNode answer = answers.path(entry.getKey());
            if (!answer.isObject()) {
                continue;
            }
            String choice = answer.path("choice").asText("");
            double confidence = answer.path("confidence").asDouble(0.0d);
            UUID categoryId = keyToCategoryId.get(choice);
            if (categoryId != null) {
                results.put(entry.getValue(), new CategorySuggestion(categoryId, confidence));
            }
        }
        return results;
    }

    private static String safeText(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\n', ' ').replace('\r', ' ').trim();
    }
}
