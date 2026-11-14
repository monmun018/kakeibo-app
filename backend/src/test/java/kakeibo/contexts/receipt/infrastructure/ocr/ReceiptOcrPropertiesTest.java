package kakeibo.contexts.receipt.infrastructure.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ReceiptOcrPropertiesTest {

    @Test
    void defaultsToGemini35FlashLite() {
        ReceiptOcrProperties properties = new ReceiptOcrProperties();

        assertEquals("gemini-3.5-flash-lite", properties.getModelName());
    }
}
