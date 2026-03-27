package com.example.kakeibo.contexts.receipt.infrastructure.llm;

import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import java.util.Locale;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class ReceiptTextParserConfiguration {

    @Bean
    @Primary
    public ReceiptTextParser receiptTextParser(
            ReceiptOcrProperties properties,
            HeuristicReceiptTextParser heuristicReceiptTextParser,
            GeminiReceiptTextParser geminiReceiptTextParser) {
        String provider = properties.getLlmProvider() == null
                ? "heuristic"
                : properties.getLlmProvider().trim().toLowerCase(Locale.ROOT);
        return switch (provider) {
            case "heuristic", "local" -> heuristicReceiptTextParser;
            case "gemini" -> geminiReceiptTextParser;
            default -> throw new IllegalStateException("Unsupported receipt OCR llm provider: " + provider);
        };
    }
}
