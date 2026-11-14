package kakeibo.contexts.receipt.infrastructure.ocr;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class NoopImageOcrAdapter implements ImageOcrAdapter {

    @Override
    public ImageOcrAuditMetadata auditMetadata() {
        return new ImageOcrAuditMetadata("noop", "image-adapter-disabled");
    }

    @Override
    public ImageOcrResult recognize(byte[] imageBytes, String fileName, String contentType) {
        return new ImageOcrResult(
                "",
                BigDecimal.ZERO,
                List.of(
                        new ImageOcrWarning(
                                "OCR_ENGINE_PLACEHOLDER",
                                "Image OCR adapter is disabled. Configure an OCR image adapter to enable image extraction.")));
    }
}
