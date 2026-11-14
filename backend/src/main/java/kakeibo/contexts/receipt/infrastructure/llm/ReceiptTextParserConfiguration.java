package kakeibo.contexts.receipt.infrastructure.llm;

import java.util.Locale;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/** Selects the primary {@link ReceiptTextParser} bean from OCR processing mode and LLM settings. */
@Configuration
public class ReceiptTextParserConfiguration {

    /**
     * Resolves the active {@link ReceiptTextParser} implementation based on processing mode and LLM
     * provider configuration.
     *
     * @throws IllegalStateException when legacy mode specifies an unsupported LLM provider
     */
    @Bean
    @Primary
    public ReceiptTextParser receiptTextParser(
            ReceiptOcrProperties properties,
            HeuristicReceiptTextParser heuristicReceiptTextParser,
            GeminiReceiptTextParser geminiReceiptTextParser) {
        String mode =
                properties.getProcessingMode() == null
                        ? "legacy"
                        : properties.getProcessingMode().trim().toLowerCase(Locale.ROOT);
        if ("jp-local".equals(mode) || "jp".equals(mode)) {
            // In JP mode, text parser is bypassed and never invoked. Heuristic parser is returned as a
            // safe local fallback without requiring Gemini API credentials.
            return heuristicReceiptTextParser;
        }

        String provider =
                properties.getLlmProvider() == null
                        ? "heuristic"
                        : properties.getLlmProvider().trim().toLowerCase(Locale.ROOT);
        return switch (provider) {
            case "heuristic", "local" -> heuristicReceiptTextParser;
            case "gemini" -> geminiReceiptTextParser;
            default ->
                    throw new IllegalStateException("Unsupported receipt OCR llm provider: " + provider);
        };
    }
}
