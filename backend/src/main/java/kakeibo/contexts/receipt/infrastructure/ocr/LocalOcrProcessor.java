package kakeibo.contexts.receipt.infrastructure.ocr;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kakeibo.contexts.receipt.application.ReceiptFieldMatcher;
import kakeibo.contexts.receipt.application.ReceiptProcessingException;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.EvidenceResult;
import kakeibo.contexts.receipt.infrastructure.ReceiptProcessingProgress;
import kakeibo.contexts.receipt.infrastructure.ocr.ImageOcrAdapter.ImageOcrAuditMetadata;
import kakeibo.contexts.receipt.infrastructure.ocr.ImageOcrAdapter.ImageOcrResult;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Extracts receipt text locally from PDFs, images or text and returns normalized OCR output. */
@Component
public class LocalOcrProcessor implements OcrProcessor {

    private static final Logger log = LoggerFactory.getLogger(LocalOcrProcessor.class);

    private static final Pattern DATE_ISO =
            Pattern.compile("\\b(20\\d{2})[-/](\\d{1,2})[-/](\\d{1,2})\\b");
    private static final Pattern MONEY_PATTERN =
            Pattern.compile(
                    "([¥￥$])?\\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\\.\\d{1,2})?|[0-9]+(?:\\.\\d{1,2})?)");

    private final ReceiptObjectStorage objectStorage;
    private final ObjectMapper objectMapper;
    private final ImageOcrAdapter imageOcrAdapter;

    /** Creates the local processor with storage, JSON and image-recognition adapters. */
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
        List<EvidenceResult> evidence = new ArrayList<>();
        StringBuilder combined = new StringBuilder();

        for (StoredReceiptFile file : files) {
            FileExtraction extraction = extract(file, warnings);
            String text = extraction.text();
            evidence.addAll(extraction.evidence());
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
            warnings.add(
                    new WarningResult("TOTAL_NOT_FOUND", "Could not detect total amount confidently"));
        }
        if (purchasedAt == null) {
            warnings.add(
                    new WarningResult("DATE_NOT_FOUND", "Could not detect purchase date confidently"));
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
                confidence,
                evidence);
    }

    @Override
    public OcrAuditMetadata auditMetadata(List<StoredReceiptFile> files) {
        boolean hasPdf =
                files.stream()
                        .anyMatch(
                                file -> {
                                    String contentType =
                                            file.contentType() == null ? "" : file.contentType().toLowerCase(Locale.ROOT);
                                    String fileName =
                                            file.fileName() == null ? "" : file.fileName().toLowerCase(Locale.ROOT);
                                    return contentType.contains("pdf") || fileName.endsWith(".pdf");
                                });
        if (hasPdf) {
            return new OcrAuditMetadata("local", "pdfbox-text-extraction");
        }

        boolean hasImage =
                files.stream()
                        .anyMatch(
                                file -> {
                                    String contentType =
                                            file.contentType() == null ? "" : file.contentType().toLowerCase(Locale.ROOT);
                                    String fileName =
                                            file.fileName() == null ? "" : file.fileName().toLowerCase(Locale.ROOT);
                                    return contentType.startsWith("image/") || isImageByName(fileName);
                                });
        if (hasImage) {
            ImageOcrAuditMetadata metadata = imageOcrAdapter.auditMetadata();
            return new OcrAuditMetadata(metadata.provider(), metadata.engine());
        }

        return new OcrAuditMetadata("local", "plain-text-pass-through");
    }

    /**
     * Routes each stored file by media type and converts adapter failures to stable receipt errors.
     */
    private FileExtraction extract(StoredReceiptFile file, List<WarningResult> warnings) {
        byte[] data = objectStorage.read(file.objectKey());
        String contentType =
                file.contentType() == null ? "" : file.contentType().toLowerCase(Locale.ROOT);
        String fileName = file.fileName() == null ? "" : file.fileName().toLowerCase(Locale.ROOT);
        log.info(
                "Extracting OCR text fileName={} contentType={} objectKey={} sizeBytes={}",
                file.fileName(),
                contentType,
                file.objectKey(),
                data.length);

        if (contentType.contains("pdf") || fileName.endsWith(".pdf")) {
            return extractPdf(data, file.objectKey());
        }
        if (contentType.startsWith("text/") || fileName.endsWith(".txt")) {
            return new FileExtraction(new String(data, StandardCharsets.UTF_8), List.of());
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
            List<EvidenceResult> evidence =
                    result.evidence() == null
                            ? List.of()
                            : result.evidence().stream()
                                    .filter(this::hasUsableEvidence)
                                    .map(
                                            ev ->
                                                    new EvidenceResult(
                                                            file.objectKey(),
                                                            ev.fieldPath(),
                                                            Math.max(1, ev.pageNumber()),
                                                            ev.ymin(),
                                                            ev.xmin(),
                                                            ev.ymax(),
                                                            ev.xmax(),
                                                            ev.extractedText(),
                                                            ev.confidenceScore()))
                                    .filter(ReceiptFieldMatcher::isUsableEvidence)
                                    .toList();
            return new FileExtraction(result.text() == null ? "" : result.text(), evidence);
        }

        warnings.add(
                new WarningResult(
                        "UNSUPPORTED_CONTENT_TYPE", "Unsupported file type for OCR: " + contentType));
        return new FileExtraction("", List.of());
    }

    /** Accepts only complete normalized boxes so absent coordinates cannot become synthetic data. */
    private boolean hasUsableEvidence(ImageOcrAdapter.ImageOcrEvidence evidence) {
        if (evidence == null
                || evidence.fieldPath() == null
                || evidence.fieldPath().isBlank()
                || evidence.ymin() == null
                || evidence.xmin() == null
                || evidence.ymax() == null
                || evidence.xmax() == null) {
            return false;
        }
        return evidence.ymin() >= 0
                && evidence.xmin() >= 0
                && evidence.ymax() <= 1000
                && evidence.xmax() <= 1000
                && evidence.ymax() > evidence.ymin()
                && evidence.xmax() > evidence.xmin();
    }

    private record FileExtraction(String text, List<EvidenceResult> evidence) {}

    private record PdfLine(String text, int pageNumber, int ymin, int xmin, int ymax, int xmax) {}

    /** Extracts text and page-grounded field evidence from every PDF page. */
    private FileExtraction extractPdf(byte[] data, String sourceObjectKey) {
        try (PDDocument document = Loader.loadPDF(data)) {
            if (document.isEncrypted()) {
                throw new ReceiptProcessingException(
                        "PDF is encrypted",
                        ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                        ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
            }
            StringBuilder text = new StringBuilder();
            List<PdfLine> lines = new ArrayList<>();
            for (int pageNumber = 1; pageNumber <= document.getNumberOfPages(); pageNumber++) {
                final int currentPageNumber = pageNumber;
                PDPage page = document.getPage(pageNumber - 1);
                float pageWidth = page.getMediaBox().getWidth();
                float pageHeight = page.getMediaBox().getHeight();
                List<PdfLine> pageLines = new ArrayList<>();
                PDFTextStripper stripper =
                        new PDFTextStripper() {
                            @Override
                            protected void writeString(String line, List<TextPosition> positions)
                                    throws IOException {
                                if (line == null || line.isBlank() || positions == null || positions.isEmpty()) {
                                    return;
                                }
                                float minX = Float.MAX_VALUE;
                                float minY = Float.MAX_VALUE;
                                float maxX = 0;
                                float maxY = 0;
                                for (TextPosition position : positions) {
                                    minX = Math.min(minX, position.getXDirAdj());
                                    minY = Math.min(minY, position.getYDirAdj());
                                    maxX = Math.max(maxX, position.getXDirAdj() + position.getWidthDirAdj());
                                    maxY = Math.max(maxY, position.getYDirAdj() + position.getHeightDir());
                                }
                                pageLines.add(
                                        new PdfLine(
                                                line.trim(),
                                                currentPageNumber,
                                                normalizeCoordinate(minY, pageHeight),
                                                normalizeCoordinate(minX, pageWidth),
                                                normalizeCoordinate(maxY, pageHeight),
                                                normalizeCoordinate(maxX, pageWidth)));
                                super.writeString(line, positions);
                            }
                        };
                stripper.setSortByPosition(true);
                stripper.setStartPage(pageNumber);
                stripper.setEndPage(pageNumber);
                String pageText = stripper.getText(document);
                if (text.length() > 0 && !pageText.isBlank()) {
                    text.append("\n");
                }
                text.append(pageText);
                lines.addAll(pageLines);
            }
            return new FileExtraction(text.toString(), pdfEvidence(sourceObjectKey, lines));
        } catch (IOException ex) {
            throw new ReceiptProcessingException(
                    "Failed to extract text from PDF",
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_PROCESSING_FAILED);
        }
    }

    /** Converts PDF points into the shared 0..1000 coordinate space. */
    private int normalizeCoordinate(float value, float dimension) {
        if (dimension <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(1000, Math.round(value / dimension * 1000)));
    }

    /** Assigns ranked merchant/date candidates and total evidence only from observed PDF geometry. */
    private List<EvidenceResult> pdfEvidence(String sourceObjectKey, List<PdfLine> lines) {
        List<EvidenceResult> evidence = new ArrayList<>();
        record ScoredMerchant(PdfLine line, int index, int score) {}
        List<ScoredMerchant> merchantCandidates = new ArrayList<>();
        List<EvidenceResult> primaryDates = new ArrayList<>();
        List<EvidenceResult> secondaryDates = new ArrayList<>();
        Set<LocalDate> seenDates = new HashSet<>();
        boolean totalSeen = false;

        for (int index = 0; index < lines.size(); index++) {
            PdfLine line = lines.get(index);
            String value = line.text();
            if (index < 12 && !ReceiptFieldMatcher.isMerchantNoiseLine(value)) {
                int boxHeight = Math.max(0, line.ymax() - line.ymin());
                merchantCandidates.add(
                        new ScoredMerchant(
                                line, index, ReceiptFieldMatcher.scoreMerchantLine(value, index, boxHeight)));
            }
            Optional<LocalDate> parsedDate = ReceiptFieldMatcher.extractValidDate(value);
            if (parsedDate.isPresent() && seenDates.add(parsedDate.get())) {
                EvidenceResult dateEvidence =
                        new EvidenceResult(
                                sourceObjectKey,
                                "transactionDate",
                                line.pageNumber(),
                                line.ymin(),
                                line.xmin(),
                                line.ymax(),
                                line.xmax(),
                                value,
                                null);
                if (ReceiptFieldMatcher.isNonPurchaseDateLine(value)) {
                    secondaryDates.add(dateEvidence);
                } else {
                    primaryDates.add(dateEvidence);
                }
            }
            if (!totalSeen
                    && List.of("total", "合計", "お買上計", "請求額").stream()
                            .anyMatch(value.toLowerCase(Locale.ROOT)::contains)
                    && MONEY_PATTERN.matcher(value).find()) {
                evidence.add(
                        new EvidenceResult(
                                sourceObjectKey,
                                "totalAmount",
                                line.pageNumber(),
                                line.ymin(),
                                line.xmin(),
                                line.ymax(),
                                line.xmax(),
                                value,
                                null));
                totalSeen = true;
            }
        }

        merchantCandidates.sort(
                Comparator.comparingInt(ScoredMerchant::score)
                        .reversed()
                        .thenComparingInt(ScoredMerchant::index));
        Set<String> seenMerchants = new HashSet<>();
        int merchantAdded = 0;
        for (ScoredMerchant candidate : merchantCandidates) {
            String key = ReceiptFieldMatcher.dedupeKey(candidate.line().text());
            if (key.isEmpty() || !seenMerchants.add(key)) {
                continue;
            }
            PdfLine line = candidate.line();
            evidence.add(
                    new EvidenceResult(
                            sourceObjectKey,
                            "merchantName",
                            line.pageNumber(),
                            line.ymin(),
                            line.xmin(),
                            line.ymax(),
                            line.xmax(),
                            line.text(),
                            null));
            merchantAdded++;
            if (merchantAdded >= 5) {
                break;
            }
        }

        List<EvidenceResult> allDates = new ArrayList<>(primaryDates);
        allDates.addAll(secondaryDates);
        for (int i = 0; i < Math.min(3, allDates.size()); i++) {
            evidence.add(allDates.get(i));
        }
        return evidence;
    }

    private String detectMerchant(String text) {
        return ReceiptFieldMatcher.detectMerchant(text);
    }

    private LocalDate detectDate(String text) {
        return ReceiptFieldMatcher.detectPurchaseDate(text);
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
        return null;
    }

    /** Scores field completeness and warning severity without claiming model-level certainty. */
    private BigDecimal calculateConfidence(
            String merchant, LocalDate purchasedAt, BigDecimal total, List<WarningResult> warnings) {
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
            score =
                    score.subtract(
                            new BigDecimal("0.10")
                                    .min(new BigDecimal("0.05").multiply(BigDecimal.valueOf(warnings.size()))));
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
        } catch (JacksonException ex) {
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
