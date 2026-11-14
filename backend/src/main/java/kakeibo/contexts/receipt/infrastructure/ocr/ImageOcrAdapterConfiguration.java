package kakeibo.contexts.receipt.infrastructure.ocr;

import java.util.Locale;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class ImageOcrAdapterConfiguration {

    @Bean
    @Primary
    public ImageOcrAdapter imageOcrAdapter(
            ReceiptOcrProperties properties,
            NoopImageOcrAdapter noopImageOcrAdapter,
            RemoteImageOcrAdapter remoteImageOcrAdapter) {
        String adapter =
                properties.getImageAdapter() == null
                        ? "noop"
                        : properties.getImageAdapter().trim().toLowerCase(Locale.ROOT);
        return switch (adapter) {
            case "noop" -> noopImageOcrAdapter;
            case "lambda" -> {
                remoteImageOcrAdapter.validateLambdaConfig();
                yield remoteImageOcrAdapter;
            }
            case "self-host" -> remoteImageOcrAdapter;
            default ->
                    throw new IllegalStateException("Unsupported receipt OCR image adapter: " + adapter);
        };
    }
}
