package kakeibo.contexts.imports.statement.infrastructure.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import kakeibo.contexts.imports.statement.domain.EncryptedPdfException;
import kakeibo.contexts.imports.statement.domain.ParseOptions;
import kakeibo.contexts.imports.statement.domain.ParseResult;
import kakeibo.contexts.imports.statement.domain.ParseWarning;
import kakeibo.contexts.imports.statement.domain.UnsupportedFormatException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

class PdfStatementParserTest {

    @Test
    void parsesSuicaProfileRowsAndKeepsRecoverableWarnings() throws Exception {
        byte[] pdf =
                pdfBytes(
                        List.of(
                                "Date Amount",
                                "08 | 09 | Mercari | 10000 | -1200",
                                "unrecognized row",
                                "2026/08/12"),
                        false);

        ParseResult result =
                new PdfStatementParser()
                        .parse(
                                new ByteArrayInputStream(pdf), "suica.pdf", options(pdf.length + 1L, 20, "SUICA"));

        assertThat(result.parserVersion()).isEqualTo("1.1.0");
        assertThat(result.items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.description()).isEqualTo("Mercari");
                            assertThat(item.amountSigned()).isEqualByComparingTo("-1200.00");
                            assertThat(item.currency()).isEqualTo("JPY");
                        });
        assertThat(result.warnings())
                .extracting(ParseWarning::code)
                .contains(ParseWarning.Code.ROW_DATE_UNPARSEABLE);
        assertThat(result.stats().pageCount()).isEqualTo(1);
    }

    @Test
    void rejectsTheStreamBeforePdfLoadingWhenTheByteLimitIsExceeded() {
        ParseOptions options = options(2, 20, "SUICA");

        assertThatThrownBy(
                        () ->
                                new PdfStatementParser()
                                        .parse(new ByteArrayInputStream(new byte[] {1, 2, 3}), "large.pdf", options))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessage("File exceeds maxBytes");
    }

    @Test
    void rejectsEncryptedPdfWithTheEstablishedErrorType() throws Exception {
        byte[] pdf = pdfBytes(List.of("Date Amount"), true);

        assertThatThrownBy(
                        () ->
                                new PdfStatementParser()
                                        .parse(
                                                new ByteArrayInputStream(pdf),
                                                "encrypted.pdf",
                                                options(pdf.length + 1L, 20, "SUICA")))
                .isInstanceOf(EncryptedPdfException.class)
                .hasMessage("PDF is encrypted");
    }

    @Test
    void rejectsPdfWhenThePageLimitIsExceeded() throws Exception {
        byte[] pdf = pdfBytes(List.of("Date Amount"), false, 2);

        assertThatThrownBy(
                        () ->
                                new PdfStatementParser()
                                        .parse(
                                                new ByteArrayInputStream(pdf),
                                                "two-pages.pdf",
                                                options(pdf.length + 1L, 1, "SUICA")))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessage("PDF has too many pages");
    }

    @Test
    void autoDetectsSuicaFromItsHeader() throws Exception {
        byte[] pdf = pdfBytes(List.of("placeholder"), false);
        String extracted = "月 日 種別 残高 入金・利用額\n08 | 09 | Mercari | 10000 | -1200\n2026/08/12";

        try (MockedConstruction<PDFTextStripper> ignored =
                mockConstruction(
                        PDFTextStripper.class,
                        (stripper, context) ->
                                when(stripper.getText(any(PDDocument.class))).thenReturn(extracted))) {
            ParseResult result =
                    new PdfStatementParser()
                            .parse(
                                    new ByteArrayInputStream(pdf), "auto.pdf", options(pdf.length + 1L, 20, "AUTO"));

            assertThat(result.items()).singleElement();
        }
    }

    @Test
    void explicitPasmoProfileKeepsItsNotImplementedOutcome() throws Exception {
        byte[] pdf = pdfBytes(List.of("Date Amount"), false);

        assertThatThrownBy(
                        () ->
                                new PdfStatementParser()
                                        .parse(
                                                new ByteArrayInputStream(pdf),
                                                "pasmo.pdf",
                                                options(pdf.length + 1L, 20, "PASMO")))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessage("PASMO parser not implemented yet");
    }

    @Test
    void explicitIcocaProfileKeepsItsNotImplementedOutcome() throws Exception {
        byte[] pdf = pdfBytes(List.of("Date Amount"), false);

        assertThatThrownBy(
                        () ->
                                new PdfStatementParser()
                                        .parse(
                                                new ByteArrayInputStream(pdf),
                                                "icoca.pdf",
                                                options(pdf.length + 1L, 20, "ICOCA")))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessage("ICOCA parser not implemented yet");
    }

    @Test
    void keepsUnsupportedProfileSelectionFailureStable() throws Exception {
        byte[] pdf = pdfBytes(List.of("Date Amount", "08 | 09 | Mercari | 10000 | -1200"), false);

        assertThatThrownBy(
                        () ->
                                new PdfStatementParser()
                                        .parse(
                                                new ByteArrayInputStream(pdf),
                                                "statement.pdf",
                                                options(pdf.length + 1L, 20, "UNKNOWN")))
                .isInstanceOf(UnsupportedFormatException.class)
                .hasMessage("NO_SUPPORTED_PROFILE");
    }

    @Test
    void parsesSamplePdf() throws Exception {
        Path pdfPath = resolveSamplePdf();
        try (InputStream in = Files.newInputStream(pdfPath)) {
            ParseResult result =
                    new PdfStatementParser().parse(in, "sample.pdf", ParseOptions.defaults());
            assertThat(result.items()).isNotEmpty();
        }
    }

    @Test
    void dumpExtractedTextForSample() throws Exception {
        Path pdfPath = resolveSamplePdf();
        try (InputStream in = Files.newInputStream(pdfPath);
                PDDocument doc = Loader.loadPDF(in.readAllBytes())) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(doc);
            System.out.println("=== Extracted text start ===");
            System.out.println(text);
            System.out.println("=== Extracted text end ===");
            assertThat(text).isNotBlank();
        }
    }

    private Path resolveSamplePdf() {
        Path[] candidates =
                new Path[] {
                    Path.of("sample.pdf").toAbsolutePath().normalize(),
                    Path.of("backend", "sample.pdf").toAbsolutePath().normalize(),
                    Path.of("src", "test", "resources", "sample.pdf").toAbsolutePath().normalize()
                };
        for (Path candidate : candidates) {
            if (Files.exists(candidate)) {
                return candidate;
            }
        }
        Assumptions.assumeTrue(false, "sample.pdf not found in known locations");
        return candidates[0];
    }

    private ParseOptions options(long maxBytes, int maxPages, String profile) {
        return new ParseOptions(
                maxBytes,
                maxPages,
                Locale.JAPAN,
                ZoneId.of("Asia/Tokyo"),
                "JPY",
                true,
                false,
                List.of(".", ","),
                3_000,
                profile);
    }

    private byte[] pdfBytes(List<String> lines, boolean encrypted) throws Exception {
        return pdfBytes(lines, encrypted, 1);
    }

    private byte[] pdfBytes(List<String> lines, boolean encrypted, int pageCount) throws Exception {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                    content.newLineAtOffset(40, 740);
                    for (String line : lines) {
                        content.showText(line);
                        content.newLineAtOffset(0, -14);
                    }
                    content.endText();
                }
            }
            if (encrypted) {
                StandardProtectionPolicy policy =
                        new StandardProtectionPolicy("owner-password", "", new AccessPermission());
                policy.setEncryptionKeyLength(128);
                document.protect(policy);
            }
            document.save(output);
            return output.toByteArray();
        }
    }
}
