package kakeibo.contexts.receipt.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmRequest;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftCorrection;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import org.junit.jupiter.api.Test;

class ReceiptPersistenceMapperTest {

    private final ReceiptPersistenceMapper mapper = new ReceiptPersistenceMapper();

    @Test
    void mapsSessionFieldsWithoutLeakingJpaState() {
        UUID receiptId = UUID.fromString("10000000-0000-0000-0000-000000000001");
        UUID userId = UUID.fromString("10000000-0000-0000-0000-000000000002");
        OffsetDateTime createdAt = OffsetDateTime.of(2026, 8, 7, 10, 0, 0, 0, ZoneOffset.UTC);
        ReceiptSessionEntity entity = new ReceiptSessionEntity();
        entity.setId(receiptId);
        entity.setUserId(userId);
        entity.setReceiptStatus("READY_FOR_REVIEW");
        entity.setProcessingStage("DRAFT_READY");
        entity.setOriginalFileName("receipt.jpg");
        entity.setOriginalContentType("image/jpeg");
        entity.setOriginalSizeBytes(1234L);
        entity.setObjectKey("receipts/original.jpg");
        entity.setPreviewObjectKey("receipts/preview.jpg");
        entity.setMerchantPreview("Store");
        entity.setTotalPreview(new BigDecimal("1200.50"));
        entity.setCurrencyPreview("JPY");
        entity.setOcrProvider("remote");
        entity.setOcrEngine("paddle");
        entity.setParserProvider("gemini");
        entity.setParserModel("gemini-2");
        entity.setParserPromptVersion("v3");
        entity.setRetryable(true);
        entity.setRegistrationAt(createdAt.minusMinutes(3));
        entity.setUploadedAt(createdAt.minusMinutes(2));
        entity.setCreatedAt(createdAt);
        entity.setUpdatedAt(createdAt.plusMinutes(1));

        ReceiptSession model = mapper.toModel(entity);

        assertEquals(receiptId, model.getId());
        assertEquals(userId, model.getUserId());
        assertEquals("READY_FOR_REVIEW", model.getReceiptStatus());
        assertEquals("DRAFT_READY", model.getProcessingStage());
        assertEquals("receipt.jpg", model.getOriginalFileName());
        assertEquals(new BigDecimal("1200.50"), model.getTotalPreview());
        assertEquals("gemini-2", model.getParserModel());
        assertEquals(createdAt.plusMinutes(1), model.getUpdatedAt());

        ReceiptSessionEntity restored = mapper.updateEntity(model, new ReceiptSessionEntity());
        assertEquals(receiptId, restored.getId());
        assertEquals("receipts/original.jpg", restored.getObjectKey());
        assertEquals("paddle", restored.getOcrEngine());
        assertEquals(createdAt, restored.getCreatedAt());
    }

    @Test
    void mapsJobAndKeepsReceiptAssociationAtPersistenceBoundary() {
        ReceiptSessionEntity receipt = sessionEntity();
        ReceiptProcessingJobEntity entity = new ReceiptProcessingJobEntity();
        UUID jobId = UUID.fromString("20000000-0000-0000-0000-000000000001");
        OffsetDateTime queuedAt = OffsetDateTime.of(2026, 8, 7, 11, 0, 0, 0, ZoneOffset.UTC);
        entity.setId(jobId);
        entity.setReceipt(receipt);
        entity.setJobStatus("RUNNING");
        entity.setStage("OCR_RUNNING");
        entity.setAttemptNo(3);
        entity.setStageAttempt(2);
        entity.setQueueMessageId("message-1");
        entity.setOcrProvider("remote");
        entity.setOcrEngine("paddle");
        entity.setRetryable(true);
        entity.setQueuedAt(queuedAt);
        entity.setStartedAt(queuedAt.plusSeconds(5));
        entity.setLastHeartbeatAt(queuedAt.plusSeconds(10));
        entity.setCreatedAt(queuedAt);
        entity.setUpdatedAt(queuedAt.plusSeconds(10));

        ReceiptProcessingJob model = mapper.toModel(entity);

        assertEquals(jobId, model.getId());
        assertEquals(receipt.getId(), model.getReceiptId());
        assertEquals(3, model.getAttemptNo());
        assertEquals("OCR_RUNNING", model.getStage());
        assertEquals(queuedAt.plusSeconds(10), model.getLastHeartbeatAt());

        ReceiptProcessingJobEntity restored =
                mapper.updateEntity(model, new ReceiptProcessingJobEntity(), receipt);
        assertSame(receipt, restored.getReceipt());
        assertEquals("message-1", restored.getQueueMessageId());
        assertEquals(2, restored.getStageAttempt());
    }

    @Test
    void mapsDraftIncludingOptimisticVersionAndAuditMetadata() {
        ReceiptSessionEntity receipt = sessionEntity();
        ReceiptDraftEntity entity = new ReceiptDraftEntity();
        UUID draftId = UUID.fromString("30000000-0000-0000-0000-000000000001");
        entity.setId(draftId);
        entity.setReceipt(receipt);
        entity.setMerchantName("Market");
        entity.setPurchasedAt(LocalDate.of(2026, 8, 7));
        entity.setCurrency("VND");
        entity.setSubtotal(new BigDecimal("100000"));
        entity.setTax(new BigDecimal("10000"));
        entity.setTotal(new BigDecimal("110000"));
        entity.setWarningsJson("[]");
        entity.setItemsJson("[]");
        entity.setConfidenceScore(new BigDecimal("0.94"));
        entity.setOcrProvider("remote");
        entity.setOcrEngine("paddle");
        entity.setParserProvider("gemini");
        entity.setParserModel("gemini-2");
        entity.setParserPromptVersion("v3");
        entity.setRawOcrTextRef("raw/ocr.txt");
        entity.setRawAiOutputRef("raw/ai.json");
        entity.setDraftStatus("ACTIVE");
        entity.setVersion(7L);
        entity.setCreatedAt(now());
        entity.setUpdatedAt(now().plusMinutes(1));

        ReceiptDraft model = mapper.toModel(entity);

        assertEquals(draftId, model.getId());
        assertEquals(receipt.getId(), model.getReceiptId());
        assertEquals(7L, model.getVersion());
        assertEquals("gemini-2", model.getParserModel());
        assertEquals("raw/ai.json", model.getRawAiOutputRef());

        ReceiptDraftEntity restored = mapper.updateEntity(model, new ReceiptDraftEntity(), receipt);
        assertSame(receipt, restored.getReceipt());
        assertEquals(7L, restored.getVersion());
        assertEquals(new BigDecimal("110000"), restored.getTotal());
    }

    @Test
    void mapsCorrectionAndConfirmationRelationshipIds() {
        ReceiptSessionEntity receipt = sessionEntity();
        ReceiptDraftEntity draft = new ReceiptDraftEntity();
        draft.setId(UUID.fromString("40000000-0000-0000-0000-000000000001"));
        draft.setReceipt(receipt);

        ReceiptDraftCorrectionEntity correctionEntity = new ReceiptDraftCorrectionEntity();
        correctionEntity.setId(UUID.fromString("40000000-0000-0000-0000-000000000002"));
        correctionEntity.setDraft(draft);
        correctionEntity.setReceipt(receipt);
        correctionEntity.setUserId(receipt.getUserId());
        correctionEntity.setSourceVersion(2L);
        correctionEntity.setTargetVersion(3L);
        correctionEntity.setStatus("PENDING");
        correctionEntity.setCorrectionsJson("{\"merchantName\":\"Store\"}");
        correctionEntity.setCreatedAt(now());

        ReceiptDraftCorrection correction = mapper.toModel(correctionEntity);
        assertEquals(draft.getId(), correction.getDraftId());
        assertEquals(receipt.getId(), correction.getReceiptId());
        assertEquals(3L, correction.getTargetVersion());

        ReceiptConfirmRequestEntity confirmEntity = new ReceiptConfirmRequestEntity();
        confirmEntity.setId(UUID.fromString("40000000-0000-0000-0000-000000000003"));
        confirmEntity.setDraft(draft);
        confirmEntity.setReceipt(receipt);
        confirmEntity.setUserId(receipt.getUserId());
        confirmEntity.setIdempotencyKey("confirm-key");
        confirmEntity.setRequestHash("hash");
        confirmEntity.setStatus("COMPLETED");
        confirmEntity.setTransactionId(UUID.fromString("40000000-0000-0000-0000-000000000004"));
        confirmEntity.setResponseJson("{\"status\":\"COMPLETED\"}");
        confirmEntity.setCreatedAt(now());
        confirmEntity.setUpdatedAt(now().plusSeconds(1));

        ReceiptConfirmRequest confirmation = mapper.toModel(confirmEntity);
        assertEquals(draft.getId(), confirmation.getDraftId());
        assertEquals(receipt.getId(), confirmation.getReceiptId());
        assertEquals("confirm-key", confirmation.getIdempotencyKey());
        assertEquals("COMPLETED", confirmation.getStatus());

        ReceiptConfirmRequestEntity restored =
                mapper.updateEntity(confirmation, new ReceiptConfirmRequestEntity(), draft, receipt);
        assertSame(draft, restored.getDraft());
        assertSame(receipt, restored.getReceipt());
        assertEquals("hash", restored.getRequestHash());
    }

    private ReceiptSessionEntity sessionEntity() {
        ReceiptSessionEntity receipt = new ReceiptSessionEntity();
        receipt.setId(UUID.fromString("90000000-0000-0000-0000-000000000001"));
        receipt.setUserId(UUID.fromString("90000000-0000-0000-0000-000000000002"));
        return receipt;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.of(2026, 8, 7, 12, 0, 0, 0, ZoneOffset.UTC);
    }
}
