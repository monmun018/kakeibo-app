package kakeibo.contexts.receipt.infrastructure.ocr;

import java.util.Locale;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Dynamically registers the active {@link ReceiptOcrPort} bean according to the configured {@code
 * receipt.ocr.processing-mode} property.
 *
 * <p>Supported modes:
 *
 * <ul>
 *   <li>{@code jp-local}: Canonical Japanese receipt model pipeline backed by local PP-OCR and
 *       trained CatBoost KIE rankers. Does not require external LLM credentials.
 *   <li>{@code legacy}: Baseline heuristic / cloud OCR pipeline with optional secondary LLM
 *       parsing.
 * </ul>
 */
@Configuration
public class ReceiptProcessingModeConfiguration {

    /**
     * Instantiates the primary ReceiptOcrPort based on the active processing mode.
     *
     * @param properties configuration properties containing the selected processing mode
     * @param localOcrProcessor legacy/heuristic OCR processor bean
     * @param jpLocalOcrProcessor trained Japanese receipt local KIE processor bean
     * @return active ReceiptOcrPort implementation
     */
    @Bean
    @Primary
    public ReceiptOcrPort receiptOcrPort(
            ReceiptOcrProperties properties,
            LocalOcrProcessor localOcrProcessor,
            JpLocalOcrProcessor jpLocalOcrProcessor) {
        String mode =
                properties.getProcessingMode() == null
                        ? "legacy"
                        : properties.getProcessingMode().trim().toLowerCase(Locale.ROOT);

        return switch (mode) {
            case "jp-local", "jp" -> jpLocalOcrProcessor;
            case "legacy", "local" -> localOcrProcessor;
            default ->
                    throw new IllegalStateException("Unsupported receipt OCR processing mode: " + mode);
        };
    }
}
