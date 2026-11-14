package kakeibo.contexts.receipt.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class ReceiptProcessingProgressTest {

    @Test
    void stageLabelReturnsKnownLabel() {
        assertEquals(
                "Calling Gemini",
                ReceiptProcessingProgress.stageLabel(ReceiptProcessingProgress.STAGE_LLM_REQUESTING));
        assertEquals(
                "Saving draft",
                ReceiptProcessingProgress.stageLabel(ReceiptProcessingProgress.STAGE_DRAFT_SAVING));
    }

    @Test
    void stageLabelReturnsRawValueForUnknownStage() {
        assertEquals("CUSTOM_STAGE", ReceiptProcessingProgress.stageLabel("CUSTOM_STAGE"));
        assertNull(ReceiptProcessingProgress.stageLabel(null));
    }
}
