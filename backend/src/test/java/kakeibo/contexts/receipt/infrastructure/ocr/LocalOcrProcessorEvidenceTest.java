package kakeibo.contexts.receipt.infrastructure.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.EvidenceResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.StoredReceiptFile;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class LocalOcrProcessorEvidenceTest {

    @Test
    void carriesImageEvidenceWithSourceAssetAndPageIdentity() {
        ReceiptObjectStorage storage = mock(ReceiptObjectStorage.class);
        ImageOcrAdapter adapter = mock(ImageOcrAdapter.class);
        when(storage.read("receipts/a.jpg")).thenReturn("Store\n2026-09-11\nTOTAL ¥1,343".getBytes());
        when(adapter.recognize(
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.eq("a.jpg"),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(
                        new ImageOcrAdapter.ImageOcrResult(
                                "Store\n2026-09-11\nTOTAL ¥1,343",
                                new BigDecimal("0.96"),
                                List.of(),
                                List.of(
                                        new ImageOcrAdapter.ImageOcrEvidence(
                                                "totalAmount",
                                                1,
                                                100,
                                                200,
                                                150,
                                                700,
                                                "TOTAL ¥1,343",
                                                new BigDecimal("0.96")))));

        OcrProcessingResult result =
                new LocalOcrProcessor(storage, new ObjectMapper(), adapter)
                        .process(List.of(new StoredReceiptFile("a.jpg", "image/jpeg", "receipts/a.jpg")));

        assertThat(result.evidence())
                .singleElement()
                .satisfies(
                        ev -> {
                            assertThat(ev).isInstanceOf(EvidenceResult.class);
                            assertThat(ev.sourceObjectKey()).isEqualTo("receipts/a.jpg");
                            assertThat(ev.fieldPath()).isEqualTo("totalAmount");
                            assertThat(ev.pageNumber()).isEqualTo(1);
                            assertThat(ev.ymax()).isEqualTo(150);
                        });
    }

    @Test
    void dropsEvidenceWithoutACompleteSourceBox() {
        ReceiptObjectStorage storage = mock(ReceiptObjectStorage.class);
        ImageOcrAdapter adapter = mock(ImageOcrAdapter.class);
        when(storage.read("receipts/a.jpg")).thenReturn("Store TOTAL 10".getBytes());
        when(adapter.recognize(
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(
                        new ImageOcrAdapter.ImageOcrResult(
                                "Store TOTAL 10",
                                BigDecimal.ONE,
                                List.of(),
                                List.of(
                                        new ImageOcrAdapter.ImageOcrEvidence(
                                                "totalAmount", 1, null, 20, 30, 40, "TOTAL 10", null))));

        OcrProcessingResult result =
                new LocalOcrProcessor(storage, new ObjectMapper(), adapter)
                        .process(List.of(new StoredReceiptFile("a.jpg", "image/jpeg", "receipts/a.jpg")));

        assertThat(result.evidence()).isEmpty();
    }

    @Test
    void extractsPdfEvidenceWithTheOriginalPageNumber() throws Exception {
        ReceiptObjectStorage storage = mock(ReceiptObjectStorage.class);
        ImageOcrAdapter adapter = mock(ImageOcrAdapter.class);
        when(storage.read("receipts/a.pdf")).thenReturn(pdfBytes());

        OcrProcessingResult result =
                new LocalOcrProcessor(storage, new ObjectMapper(), adapter)
                        .process(List.of(new StoredReceiptFile("a.pdf", "application/pdf", "receipts/a.pdf")));

        assertThat(result.evidence()).isNotEmpty();
        assertThat(result.evidence()).allMatch(ev -> ev.pageNumber() >= 1);
        assertThat(result.evidence()).anyMatch(ev -> ev.pageNumber() == 3);
        assertThat(result.evidence()).allMatch(ev -> ev.sourceObjectKey().equals("receipts/a.pdf"));
    }

    private byte[] pdfBytes() throws Exception {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (String line : List.of("Store", "2026-09-11", "TOTAL ¥1,343")) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(50, 700);
                    content.showText(line.replace("¥", "Y"));
                    content.endText();
                }
            }
            document.save(output);
            return output.toByteArray();
        }
    }
}
