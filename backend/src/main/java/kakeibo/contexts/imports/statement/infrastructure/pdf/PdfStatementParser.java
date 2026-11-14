package kakeibo.contexts.imports.statement.infrastructure.pdf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kakeibo.contexts.imports.statement.application.StatementParser;
import kakeibo.contexts.imports.statement.domain.EncryptedPdfException;
import kakeibo.contexts.imports.statement.domain.ParseFailureException;
import kakeibo.contexts.imports.statement.domain.ParseOptions;
import kakeibo.contexts.imports.statement.domain.ParseResult;
import kakeibo.contexts.imports.statement.domain.ParseStats;
import kakeibo.contexts.imports.statement.domain.ParseWarning;
import kakeibo.contexts.imports.statement.domain.ParsedTransaction;
import kakeibo.contexts.imports.statement.domain.StatementMetadata;
import kakeibo.contexts.imports.statement.domain.UnsupportedFormatException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * Extracts transactions from supported PDF statement profiles while keeping provider-specific
 * parsers private until they gain an independent caller or lifecycle.
 */
@Component
public final class PdfStatementParser implements StatementParser {

    private static final String PARSER_VERSION = "1.1.0";

    /** Creates the PDF statement parser. */
    public PdfStatementParser() {}

    /** Parses one bounded PDF stream using either the requested profile or automatic detection. */
    @Override
    public ParseResult parse(InputStream pdfStream, String filename, ParseOptions options) {
        ParseOptions opts = options == null ? ParseOptions.defaults() : options;
        byte[] data = readBytesWithLimit(pdfStream, opts.maxBytes());
        try (PDDocument document = Loader.loadPDF(data)) {
            if (document.isEncrypted()) {
                throw new EncryptedPdfException("PDF is encrypted");
            }
            if (document.getNumberOfPages() > opts.maxPages()) {
                throw new UnsupportedFormatException("PDF has too many pages");
            }
            String text = extractText(document);
            if (text == null || text.isBlank()) {
                throw new UnsupportedFormatException("PDF_TEXT_EMPTY");
            }
            List<String> lines = sanitizeLines(text);
            if (lines.isEmpty()) {
                throw new UnsupportedFormatException("PDF_TEXT_EMPTY");
            }

            List<ProfileParser> profiles =
                    List.of(new SuicaParser(), new PasmoParser(), new IcocaParser());
            ProfileParser selected = selectProfile(profiles, lines, opts.profileHint());
            if (selected == null) {
                throw new UnsupportedFormatException("NO_SUPPORTED_PROFILE");
            }
            return selected.parse(lines, document, filename, opts);
        } catch (UnsupportedFormatException | EncryptedPdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ParseFailureException("Failed to parse PDF", ex);
        }
    }

    /** Honors an explicit supported profile, otherwise selects the first conservative detector. */
    private static ProfileParser selectProfile(
            List<ProfileParser> profiles, List<String> lines, String hint) {
        if (hint != null && !"AUTO".equalsIgnoreCase(hint)) {
            for (ProfileParser profile : profiles) {
                if (profile.name().equalsIgnoreCase(hint)) {
                    return profile;
                }
            }
            return null;
        }
        for (ProfileParser profile : profiles) {
            if (profile.supports(lines)) {
                return profile;
            }
        }
        return null;
    }

    /**
     * Reads incrementally and rejects oversized input before PDF loading allocates its structures.
     */
    private static byte[] readBytesWithLimit(InputStream in, long maxBytes) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new UnsupportedFormatException("File exceeds maxBytes");
                }
                bos.write(buffer, 0, read);
            }
            return bos.toByteArray();
        } catch (IOException e) {
            throw new ParseFailureException("Failed to read PDF stream", e);
        }
    }

    /** Extracts text in visual order so table row token order remains stable. */
    private static String extractText(PDDocument document) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        return stripper.getText(document);
    }

    /** Normalizes PDF whitespace and control artifacts while retaining only meaningful lines. */
    private static List<String> sanitizeLines(String text) {
        String[] rawLines = text.split("\\r?\\n");
        List<String> lines = new ArrayList<>(rawLines.length);
        for (String raw : rawLines) {
            String sanitized =
                    raw.replace('\u00A0', ' ')
                            .replaceAll("[\\t]+", " ")
                            .replaceAll(" +", " ")
                            .replaceAll("\\p{Cntrl}&&[^\\r\\n\\t]", "")
                            .trim();
            if (!sanitized.isEmpty()) {
                lines.add(sanitized);
            }
        }
        return lines;
    }

    /** Defines the private lifecycle shared by statement profiles within the PDF capability. */
    private interface ProfileParser {
        /** Returns the stable profile selector name. */
        String name();

        /** Conservatively reports whether extracted lines match this profile. */
        boolean supports(List<String> lines);

        /** Parses normalized extracted lines into the shared Statement domain result. */
        ParseResult parse(
                List<String> lines, PDDocument document, String filename, ParseOptions options);
    }

    private static final class SuicaParser implements ProfileParser {
        private static final Pattern HEADER_JP = Pattern.compile("月.*日.*種別.*残高.*入金・利用額");
        private static final Pattern FOOTER_PATTERN =
                Pattern.compile("\\(\\d+/\\d+\\)|ご利用ありがとうございます|東日本旅客鉄道株式会社");
        private static final Pattern FOOTER_DATE = Pattern.compile("(\\d{4})/(\\d{1,2})/(\\d{1,2})");
        private static final Pattern MASKED_CARD =
                Pattern.compile("JE\\*\\*\\*\\* \\*\\*\\*\\* \\*\\*\\*\\* (\\d{4})");
        private static final Pattern MONTH_DAY =
                Pattern.compile("^(?<month>\\d{1,2})\\s*(\\||\\s+)\\s*(?<day>\\d{1,2})\\b");
        private static final Pattern FULL_DATE_SLASH =
                Pattern.compile("^(?<date>\\d{2}/\\d{2}/\\d{4})\\b");
        private static final Pattern FULL_DATE_ISO =
                Pattern.compile("^(?<date>\\d{4}-\\d{2}-\\d{2})\\b");
        private static final Pattern AMOUNT_PATTERN =
                Pattern.compile(
                        "(?<amount>([+-])?([¥\\\\]|\\p{Sc})?\\s*\\d[\\d,\\.\\s]*\\d(\\.\\d+|,\\d+)?)(\\s*(?<dc>DR|CR))?\\s*$");

        @Override
        public String name() {
            return "SUICA";
        }

        @Override
        public boolean supports(List<String> lines) {
            return lines.stream().anyMatch(l -> HEADER_JP.matcher(l).find());
        }

        @Override
        public ParseResult parse(
                List<String> lines, PDDocument document, String filename, ParseOptions options) {
            LocalDate footerDate = findFooterDate(lines);
            String accountLast4 = findAccountLast4(lines);
            String titleLine = findTitleLine(lines);
            int headerIndex = locateHeaderIndex(lines, options.strictHeaderMatch());
            if (headerIndex < 0) {
                throw new UnsupportedFormatException("NO_TABLE_HEADER");
            }
            List<String> bodyLines = collectBodyLines(lines, headerIndex + 1);
            List<ParseWarning> warnings = new ArrayList<>();
            List<ParsedTransaction> items = new ArrayList<>();
            for (int i = 0; i < bodyLines.size(); i++) {
                String line = bodyLines.get(i);
                Optional<ParsedTransaction> parsed =
                        parseRow(line, footerDate, options.locale(), options.defaultCurrency(), warnings, i);
                parsed.ifPresent(items::add);
            }
            if (items.isEmpty()) {
                throw new UnsupportedFormatException("NO_ROWS_PARSED");
            }
            ParseStats stats =
                    new ParseStats(
                            document.getNumberOfPages(), lines.size(), bodyLines.size(), items.size(), 0);
            StatementMetadata metadata =
                    new StatementMetadata(
                            null, accountLast4, options.defaultCurrency(), null, null, null, titleLine);
            return new ParseResult(metadata, items, warnings, stats, PARSER_VERSION);
        }

        /** Finds the statement date used to infer years for month/day-only rows. */
        private LocalDate findFooterDate(List<String> lines) {
            for (String line : lines) {
                Matcher m = FOOTER_DATE.matcher(line);
                if (m.find()) {
                    int y = Integer.parseInt(m.group(1));
                    int mo = Integer.parseInt(m.group(2));
                    int d = Integer.parseInt(m.group(3));
                    return LocalDate.of(y, mo, d);
                }
            }
            return null;
        }

        /** Extracts the masked card suffix when present in statement metadata. */
        private String findAccountLast4(List<String> lines) {
            for (String line : lines) {
                Matcher m = MASKED_CARD.matcher(line);
                if (m.find()) {
                    return m.group(1);
                }
            }
            return null;
        }

        /** Retains the first Suica balance-history title for preview metadata. */
        private String findTitleLine(List<String> lines) {
            for (String line : lines) {
                if (line.contains("残高履歴")) {
                    return line;
                }
            }
            return null;
        }

        /**
         * Locates the Japanese header, allowing the established English fallback only in loose mode.
         */
        private int locateHeaderIndex(List<String> lines, boolean strict) {
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (HEADER_JP.matcher(line).find()) {
                    return i;
                }
                if (!strict
                        && line.toLowerCase(Locale.ROOT).contains("date")
                        && line.toLowerCase(Locale.ROOT).contains("amount")) {
                    return i;
                }
            }
            return -1;
        }

        /** Collects candidate rows while removing repeated headers and known footer lines. */
        private List<String> collectBodyLines(List<String> lines, int startIndex) {
            List<String> body = new ArrayList<>();
            for (int i = startIndex; i < lines.size(); i++) {
                String line = lines.get(i);
                if (HEADER_JP.matcher(line).find()) {
                    continue; // repeated header on new page
                }
                if (FOOTER_PATTERN.matcher(line).find()) {
                    continue;
                }
                body.add(line);
            }
            return body;
        }

        /** Parses one candidate row and records recoverable date, amount, and tokenization warnings. */
        private Optional<ParsedTransaction> parseRow(
                String line,
                LocalDate footerDate,
                Locale locale,
                String defaultCurrency,
                List<ParseWarning> warnings,
                int currentIndex) {
            Matcher monthDay = MONTH_DAY.matcher(line);
            Matcher fullSlash = FULL_DATE_SLASH.matcher(line);
            Matcher fullIso = FULL_DATE_ISO.matcher(line);
            LocalDate date = null;
            int cursorEnd = 0;
            if (monthDay.find()) {
                int month = Integer.parseInt(monthDay.group("month"));
                int day = Integer.parseInt(monthDay.group("day"));
                int year = inferYear(month, footerDate);
                date = LocalDate.of(year, month, day);
                cursorEnd = monthDay.end();
            } else if (fullSlash.find()) {
                date =
                        LocalDate.parse(
                                fullSlash.group("date"),
                                java.time.format.DateTimeFormatter.ofPattern("MM/dd/yyyy"));
                cursorEnd = fullSlash.end();
            } else if (fullIso.find()) {
                date = LocalDate.parse(fullIso.group("date"));
                cursorEnd = fullIso.end();
            } else {
                warnings.add(
                        new ParseWarning(
                                ParseWarning.Code.ROW_DATE_UNPARSEABLE, "Cannot parse date", currentIndex, line));
                return Optional.empty();
            }

            String remainder = line.substring(cursorEnd).trim();
            String[] cells = remainder.contains("|") ? remainder.split("\\|") : remainder.split("\\s+");
            List<String> tokens = new ArrayList<>();
            for (String cell : cells) {
                String token = cell.trim();
                if (!token.isEmpty()) {
                    tokens.add(token);
                }
            }
            if (tokens.isEmpty()) {
                warnings.add(
                        new ParseWarning(
                                ParseWarning.Code.SUSPICIOUS_TOKENIZATION, "No tokens found", currentIndex, line));
                return Optional.empty();
            }

            int deltaIndex = findAmountIndexFromEnd(tokens, locale, warnings, currentIndex);
            if (deltaIndex < 0) {
                warnings.add(
                        new ParseWarning(
                                ParseWarning.Code.ROW_AMOUNT_NOT_FOUND, "Amount missing", currentIndex, line));
                return Optional.empty();
            }
            String deltaToken = tokens.get(deltaIndex);
            Optional<BigDecimal> amountOpt =
                    parseAmount(
                            deltaToken, locale, warnings, currentIndex, ParseWarning.Code.ROW_AMOUNT_UNPARSEABLE);
            if (amountOpt.isEmpty()) {
                warnings.add(
                        new ParseWarning(
                                ParseWarning.Code.ROW_AMOUNT_NOT_FOUND, "Amount missing", currentIndex, line));
                return Optional.empty();
            }
            BigDecimal amount = amountOpt.get();

            BigDecimal runningBalance = null;
            String balanceToken = null;
            if (deltaIndex - 1 >= 0) {
                balanceToken = tokens.get(deltaIndex - 1);
                runningBalance =
                        parseAmount(
                                        balanceToken,
                                        locale,
                                        warnings,
                                        currentIndex,
                                        ParseWarning.Code.BALANCE_UNPARSEABLE)
                                .orElse(null);
            }

            List<String> descTokens =
                    tokens.subList(0, Math.max(0, deltaIndex - (runningBalance != null ? 1 : 0)));
            String description = String.join(" ", descTokens).trim();
            if (description.isEmpty()) {
                description = deltaToken;
                warnings.add(
                        new ParseWarning(
                                ParseWarning.Code.ROW_MISSING_DESCRIPTION,
                                "Description missing",
                                currentIndex,
                                line));
            }

            ParsedTransaction.Type type = determineType(deltaToken, amount);
            String currency = detectCurrency(balanceToken, deltaToken, defaultCurrency);

            return Optional.of(
                    new ParsedTransaction(date, description, amount, currency, type, runningBalance, line));
        }

        /**
         * Infers direction from explicit debit/credit markers before falling back to the amount sign.
         */
        private ParsedTransaction.Type determineType(String rawAmount, BigDecimal amount) {
            if (rawAmount != null && rawAmount.toUpperCase(Locale.ROOT).contains("DR")) {
                return ParsedTransaction.Type.EXPENSE;
            }
            if (rawAmount != null && rawAmount.toUpperCase(Locale.ROOT).contains("CR")) {
                return ParsedTransaction.Type.INCOME;
            }
            if (amount.signum() < 0) {
                return ParsedTransaction.Type.EXPENSE;
            }
            if (amount.signum() > 0) {
                return ParsedTransaction.Type.INCOME;
            }
            return ParsedTransaction.Type.INCOME;
        }

        /** Detects the legacy yen marker and otherwise preserves the caller's default currency. */
        private String detectCurrency(String balanceToken, String deltaToken, String fallback) {
            if (balanceToken != null && balanceToken.startsWith("\\")) {
                return "JPY";
            }
            if (deltaToken != null && deltaToken.startsWith("\\")) {
                return "JPY";
            }
            return fallback;
        }

        /** Selects the right-most parseable amount because statement rows end with their delta. */
        private int findAmountIndexFromEnd(
                List<String> tokens, Locale locale, List<ParseWarning> warnings, int rowIndex) {
            for (int i = tokens.size() - 1; i >= 0; i--) {
                if (parseAmount(
                                tokens.get(i), locale, warnings, rowIndex, ParseWarning.Code.ROW_AMOUNT_UNPARSEABLE)
                        .isPresent()) {
                    return i;
                }
            }
            return -1;
        }

        /** Normalizes currency/grouping characters and emits the supplied warning code on failure. */
        private Optional<BigDecimal> parseAmount(
                String token,
                Locale locale,
                List<ParseWarning> warnings,
                int rowIndex,
                ParseWarning.Code code) {
            if (token == null || token.isBlank()) {
                return Optional.empty();
            }
            Matcher m = AMOUNT_PATTERN.matcher(token.trim());
            if (!m.find()) {
                warnings.add(new ParseWarning(code, "Unparseable amount token", rowIndex, token));
                return Optional.empty();
            }
            String amountStr = m.group("amount");
            String normalized =
                    amountStr.replace("\\", "").replace("¥", "").replace(",", "").replace(" ", "");
            try {
                BigDecimal value = new BigDecimal(normalized);
                return Optional.of(value.setScale(2, RoundingMode.HALF_UP));
            } catch (NumberFormatException ex) {
                warnings.add(new ParseWarning(code, "Number format error", rowIndex, token));
                return Optional.empty();
            }
        }

        /** Assigns December-like rows before a January footer to the previous calendar year. */
        private int inferYear(int month, LocalDate footerDate) {
            if (footerDate == null) {
                return Year.now().getValue();
            }
            int footerYear = footerDate.getYear();
            int footerMonth = footerDate.getMonthValue();
            if (month > footerMonth) {
                return footerYear - 1; // wrap-around (e.g., Dec rows for Jan statement)
            }
            return footerYear;
        }
    }

    private static final class PasmoParser implements ProfileParser {
        @Override
        public String name() {
            return "PASMO";
        }

        @Override
        public boolean supports(List<String> lines) {
            // No sample yet; leave detection conservative
            return false;
        }

        @Override
        public ParseResult parse(
                List<String> lines, PDDocument document, String filename, ParseOptions options) {
            throw new UnsupportedFormatException("PASMO parser not implemented yet");
        }
    }

    private static final class IcocaParser implements ProfileParser {
        @Override
        public String name() {
            return "ICOCA";
        }

        @Override
        public boolean supports(List<String> lines) {
            // No sample yet; leave detection conservative
            return false;
        }

        @Override
        public ParseResult parse(
                List<String> lines, PDDocument document, String filename, ParseOptions options) {
            throw new UnsupportedFormatException("ICOCA parser not implemented yet");
        }
    }
}
