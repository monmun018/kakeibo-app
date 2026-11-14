package kakeibo.contexts.receipt.infrastructure.ocr;

import java.util.List;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Projects Spring-bound receipt properties into the narrow application configuration contract. */
@Component
@RequiredArgsConstructor
public class PropertiesReceiptProcessingPolicy implements ReceiptProcessingPolicy {
    private final ReceiptOcrProperties properties;

    @Override
    public long maxFileSizeBytes() {
        return properties.getMaxFileSizeBytes();
    }

    @Override
    public List<String> allowedContentTypes() {
        return List.copyOf(properties.getAllowedContentTypes());
    }

    @Override
    public int awaitingUploadTtlMinutes() {
        return properties.getAwaitingUploadTtlMinutes();
    }

    @Override
    public int previewUrlTtlMinutes() {
        return properties.getPreviewUrlTtlMinutes();
    }

    @Override
    public int queuedTimeoutMinutes() {
        return properties.getQueuedTimeoutMinutes();
    }

    @Override
    public int processingTimeoutMinutes() {
        return properties.getProcessingTimeoutMinutes();
    }

    @Override
    public String processingMode() {
        return properties.getProcessingMode();
    }

    @Override
    public String profile() {
        return properties.getProfile();
    }
}
