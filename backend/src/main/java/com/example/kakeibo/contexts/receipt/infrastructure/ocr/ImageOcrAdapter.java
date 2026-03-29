package com.example.kakeibo.contexts.receipt.infrastructure.ocr;

import java.math.BigDecimal;
import java.util.List;

public interface ImageOcrAdapter {

    ImageOcrResult recognize(byte[] imageBytes, String fileName, String contentType);

    default ImageOcrAuditMetadata auditMetadata() {
        return new ImageOcrAuditMetadata("unknown", "unknown");
    }

    record ImageOcrWarning(String code, String message) {}

    record ImageOcrAuditMetadata(String provider, String engine) {}

    record ImageOcrResult(String text, BigDecimal confidenceScore, List<ImageOcrWarning> warnings) {}
}
