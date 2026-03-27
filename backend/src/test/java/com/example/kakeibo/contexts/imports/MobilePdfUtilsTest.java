package com.example.kakeibo.contexts.imports;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class MobilePdfUtilsTest {

    @Test
    void parsesSamplePdf() throws Exception {
        Path pdfPath = resolveSamplePdf();
        try (InputStream in = Files.newInputStream(pdfPath)) {
            ParseResult result = MobilePdfUtils.parse(in, "sample.pdf", ParseOptions.defaults());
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
        Path[] candidates = new Path[] {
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
}
