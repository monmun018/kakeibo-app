package com.example.kakeibo.contexts.receipt.infrastructure.ocr;

import com.example.kakeibo.api.error.UnprocessableException;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingException;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingProgress;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ImageOcrAdapter.ImageOcrAuditMetadata;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ImageOcrAdapter.ImageOcrResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LocalOcrProcessor implements OcrProcessor {

    private static final Logger log = LoggerFactory.getLogger(LocalOcrProcessor.class);

    private static final Pattern DATE_ISO = Pattern.compile("\\b(20\\d{2})[-/](\\d{1,2})[-/](\\d{1,2})\\b");
    private static final Pattern MONEY_PATTERN = Pattern.compile("([¥￥$])?\\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\\.\\d{1,2})?|[0-9]+(?:\\.\\d{1,2})?)");

    private final ReceiptObjectStorage objectStorage;
    private final ObjectMapper objectMapper;
    private final ImageOcrAdapter imageOcrAdapter;

    public LocalOcrProcessor(
            ReceiptObjectStorage objectStorage,
            ObjectMapper objectMapper,
            ImageOcrAdapter imageOcrAdapter) {
        this.objectStorage = objectStorage;
        this.objectMapper = objectMapper;
        this.imageOcrAdapter = imageOcrAdapter;
    }

    @Override
    public OcrProcessingResult process(List<StoredReceiptFile> files) {
        List<WarningResult> warnings = new ArrayList<>();
        StringBuilder combined = new StringBuilder();

        for (StoredReceiptFile file : files) {
            String text = extractText(file, warnings);
            if (text == null || text.isBlank()) {
                continue;
            }
            if (combined.length() > 0) {
                combined.append("\n");
            }
            combined.append(text.trim()).append("\n");
        }

        String rawText = combined.toString().trim();
        if (rawText.isBlank()) {
            throw new ReceiptProcessingException(
                    "OCR could not extract readable text from uploaded files",
                    ReceiptProcessingProgress.STAGE_OCR_DONE,
                    ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
        }

        String merchant = detectMerchant(rawText);
        LocalDate purchasedAt = detectDate(rawText);
        BigDecimal total = detectTotal(rawText);
        BigDecimal tax = detectByKeyword(rawText, List.of("tax", "消費税", "税"));
        BigDecimal subtotal = detectByKeyword(rawText, List.of("subtotal", "小計"));
        if (subtotal == null && total != null && tax != null) {
            subtotal = total.subtract(tax);
        }
        String currency = detectCurrency(rawText);

        if (total == null) {
            warnings.add(new WarningResult("TOTAL_NOT_FOUND", "Could not detect total amount confidently"));
        }
        if (purchasedAt == null) {
            warnings.add(new WarningResult("DATE_NOT_FOUND", "Could not detect purchase date confidently"));
        }

        BigDecimal confidence = calculateConfidence(merchant, purchasedAt, total, warnings);

        Map<String, Object> parsed = new LinkedHashMap<>();
        parsed.put("merchantName", merchant);
        parsed.put("purchasedAt", purchasedAt != null ? purchasedAt.toString() : null);
        parsed.put("currency", currency);
        parsed.put("subtotal", subtotal);
        parsed.put("tax", tax);
        parsed.put("total", total);
        parsed.put("items", List.of());
        parsed.put("warnings", warnings);
        parsed.put("confidenceScore", confidence);

        String parsedJson = writeJson(parsed);
        return new OcrProcessingResult(
                rawText,
                parsedJson,
                parsedJson,
                merchant,
                purchasedAt,
                currency,
                subtotal,
                tax,
                total,
                List.of(),
                warnings,
                confidence);
    }

    @Override
    public OcrAuditMetadata auditMetadata(List<StoredReceiptFile> files) {
        boolean hasPdf = files.stream().anyMatch(file -> {
            String contentType = file.contentType() == null ? "" : file.contentType().toLowerCase(Locale.ROOT);
            String fileName = file.fileName() == null ? "" : file.fileName().toLowerCase(Locale.ROOT);
            return contentType.contains("pdf") || fileName.endsWith(".pdf");
        });
        if (hasPdf) {
            return new OcrAuditMetadata("local", "pdfbox-text-extraction");
        }

        boolean hasImage = files.stream().anyMatch(file -> {
            String contentType = file.contentType() == null ? "" : file.contentType().toLowerCase(Locale.ROOT);
            String fileName = file.fileName() == null ? "" : file.fileName().toLowerCase(Locale.ROOT);
            return contentType.startsWith("image/") || isImageByName(fileName);
        });
        if (hasImage) {
            ImageOcrAuditMetadata metadata = imageOcrAdapter.auditMetadata();
            return new OcrAuditMetadata(metadata.provider(), metadata.engine());
        }

        return new OcrAuditMetadata("local", "plain-text-pass-through");
    }

    private String extractText(StoredReceiptFile file, List<WarningResult> warnings) {
        byte[] data = objectStorage.read(file.objectKey());
        String contentType = file.contentType() == null ? "" : file.contentType().toLowerCase(Locale.ROOT);
        String fileName = file.fileName() == null ? "" : file.fileName().toLowerCase(Locale.ROOT);
        log.info(
                "Extracting OCR text fileName={} contentType={} objectKey={} sizeBytes={}",
                file.fileName(),
                contentType,
                file.objectKey(),
                data.length);

        if (contentType.contains("pdf") || fileName.endsWith(".pdf")) {
            return extractPdfText(data);
        }
        if (contentType.startsWith("text/") || fileName.endsWith(".txt")) {
            return new String(data, StandardCharsets.UTF_8);
        }
        if (contentType.startsWith("image/") || isImageByName(fileName)) {
            log.info(
                    "Sending image to OCR adapter fileName={} contentType={} objectKey={} sizeBytes={}",
                    file.fileName(),
                    contentType,
                    file.objectKey(),
                    data.length);
            ImageOcrResult result = imageOcrAdapter.recognize(data, file.fileName(), contentType);
            for (var warning : result.warnings()) {
                warnings.add(new WarningResult(warning.code(), warning.message()));
            }
            return result.text() == null ? "" : result.text();
        }

        warnings.add(new WarningResult("UNSUPPORTED_CONTENT_TYPE", "Unsupported file type for OCR: " + contentType));
        return "";
    }

    private String extractPdfText(byte[] data) {
        try (PDDocument document = Loader.loadPDF(data)) {
            if (document.isEncrypted()) {
                throw new ReceiptProcessingException(
                        "PDF is encrypted",
                        ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                        ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        } catch (IOException ex) {
            throw new ReceiptProcessingException(
                    "Failed to extract text from PDF",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
        }
    }

    private String detectMerchant(String text) {
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() < 2) {
                continue;
            }
            return trimmed.length() > 160 ? trimmed.substring(0, 160) : trimmed;
        }
        return null;
    }

    private LocalDate detectDate(String text) {
        Matcher m = DATE_ISO.matcher(text);
        if (m.find()) {
            int y = Integer.parseInt(m.group(1));
            int mon = Integer.parseInt(m.group(2));
            int day = Integer.parseInt(m.group(3));
            try {
                return LocalDate.of(y, mon, day);
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    private BigDecimal detectTotal(String text) {
        BigDecimal totalByKeyword = detectByKeyword(text, List.of("total", "合計", "お買上計", "請求額"));
        if (totalByKeyword != null) {
            return totalByKeyword;
        }

        Matcher matcher = MONEY_PATTERN.matcher(text);
        BigDecimal max = null;
        while (matcher.find()) {
            BigDecimal value = parseMoney(matcher.group(2));
            if (value == null) {
                continue;
            }
            if (max == null || value.compareTo(max) > 0) {
                max = value;
            }
        }
        return max;
    }

    private BigDecimal detectByKeyword(String text, List<String> keywords) {
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String lower = line.toLowerCase(Locale.ROOT);
            boolean matched = keywords.stream().anyMatch(lower::contains);
            if (!matched) {
                continue;
            }
            Matcher m = MONEY_PATTERN.matcher(line);
            BigDecimal last = null;
            while (m.find()) {
                BigDecimal value = parseMoney(m.group(2));
                if (value != null) {
                    last = value;
                }
            }
            if (last != null) {
                return last;
            }
        }
        return null;
    }

    private BigDecimal parseMoney(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.replace(",", "")).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String detectCurrency(String text) {
        if (text.contains("¥") || text.contains("￥") || text.contains("JPY")) {
            return "JPY";
        }
        if (text.contains("$") || text.contains("USD")) {
            return "USD";
        }
        if (text.contains("VND") || text.contains("₫")) {
            return "VND";
        }
        return "JPY";
    }

    private BigDecimal calculateConfidence(String merchant, LocalDate purchasedAt, BigDecimal total, List<WarningResult> warnings) {
        BigDecimal score = new BigDecimal("0.40");
        if (merchant != null && !merchant.isBlank()) {
            score = score.add(new BigDecimal("0.20"));
        }
        if (purchasedAt != null) {
            score = score.add(new BigDecimal("0.20"));
        }
        if (total != null) {
            score = score.add(new BigDecimal("0.20"));
        }
        if (!warnings.isEmpty()) {
            score = score.subtract(new BigDecimal("0.10").min(new BigDecimal("0.05").multiply(BigDecimal.valueOf(warnings.size()))));
        }
        if (score.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        if (score.compareTo(BigDecimal.ONE) > 0) {
            return BigDecimal.ONE;
        }
        return score.setScale(4, RoundingMode.HALF_UP);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize parse payload", ex);
        }
    }

    private boolean isImageByName(String fileName) {
        return fileName.endsWith(".jpg")
                || fileName.endsWith(".jpeg")
                || fileName.endsWith(".png")
                || fileName.endsWith(".webp")
                || fileName.endsWith(".bmp")
                || fileName.endsWith(".tif")
                || fileName.endsWith(".tiff");
    }
}
