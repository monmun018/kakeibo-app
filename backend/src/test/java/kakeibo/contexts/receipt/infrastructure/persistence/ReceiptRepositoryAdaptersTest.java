package kakeibo.contexts.receipt.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrection;
import kakeibo.contexts.receipt.domain.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import org.junit.jupiter.api.Test;

class ReceiptRepositoryAdaptersTest {

    @Test
    void sessionRepositoryReturnsDatabaseGeneratedIdentity() {
        ReceiptSessionJpaRepository repository = mock(ReceiptSessionJpaRepository.class);
        ReceiptPersistenceMapper mapper = new ReceiptPersistenceMapper();
        UUID generatedId = UUID.fromString("51000000-0000-0000-0000-000000000001");
        when(repository.save(any(ReceiptSessionEntity.class)))
                .thenAnswer(
                        invocation -> {
                            ReceiptSessionEntity entity = invocation.getArgument(0);
                            entity.setId(generatedId);
                            return entity;
                        });
        JpaReceiptSessionRepository store = new JpaReceiptSessionRepository(repository, mapper);
        ReceiptSession session = new ReceiptSession();
        session.setUserId(UUID.fromString("51000000-0000-0000-0000-000000000002"));
        session.setReceiptStatus("AWAITING_UPLOAD");
        session.setOriginalFileName("receipt.jpg");
        session.setOriginalContentType("image/jpeg");
        session.setCreatedAt(now());
        session.setUpdatedAt(now());

        ReceiptSession saved = store.save(session);

        assertEquals(generatedId, saved.getId());
        assertEquals("AWAITING_UPLOAD", saved.getReceiptStatus());
    }

    @Test
    void jobRepositoryMapsLockedJobToFrameworkFreeState() {
        ReceiptProcessingJobJpaRepository jobs = mock(ReceiptProcessingJobJpaRepository.class);
        ReceiptSessionJpaRepository sessions = mock(ReceiptSessionJpaRepository.class);
        ReceiptPersistenceMapper mapper = new ReceiptPersistenceMapper();
        UUID jobId = UUID.fromString("52000000-0000-0000-0000-000000000001");
        UUID receiptId = UUID.fromString("52000000-0000-0000-0000-000000000002");
        ReceiptSessionEntity receipt = new ReceiptSessionEntity();
        receipt.setId(receiptId);
        ReceiptProcessingJobEntity entity = new ReceiptProcessingJobEntity();
        entity.setId(jobId);
        entity.setReceipt(receipt);
        entity.setJobStatus("QUEUED");
        entity.setStage("QUEUED");
        entity.setQueuedAt(now());
        entity.setCreatedAt(now());
        entity.setUpdatedAt(now());
        when(jobs.findForUpdate(jobId)).thenReturn(Optional.of(entity));
        JpaReceiptJobRepository store = new JpaReceiptJobRepository(jobs, sessions, mapper);

        ReceiptProcessingJob locked = store.findForUpdate(jobId).orElseThrow();

        assertEquals(jobId, locked.getId());
        assertEquals(receiptId, locked.getReceiptId());
        assertEquals("QUEUED", locked.getJobStatus());
    }

    @Test
    void draftCorrectionRepositoryPersistsOnlyCorrectionHistory() {
        ReceiptDraftCorrectionJpaRepository corrections = mock(ReceiptDraftCorrectionJpaRepository.class);
        ReceiptDraftJpaRepository drafts = mock(ReceiptDraftJpaRepository.class);
        ReceiptSessionJpaRepository sessions = mock(ReceiptSessionJpaRepository.class);
        ReceiptPersistenceMapper mapper = new ReceiptPersistenceMapper();
        UUID correctionId = UUID.fromString("53000000-0000-0000-0000-000000000001");
        UUID draftId = UUID.fromString("53000000-0000-0000-0000-000000000002");
        UUID receiptId = UUID.fromString("53000000-0000-0000-0000-000000000003");
        ReceiptDraftEntity draftEntity = new ReceiptDraftEntity();
        draftEntity.setId(draftId);
        ReceiptSessionEntity receiptEntity = new ReceiptSessionEntity();
        receiptEntity.setId(receiptId);
        draftEntity.setReceipt(receiptEntity);
        when(drafts.getReferenceById(draftId)).thenReturn(draftEntity);
        when(sessions.getReferenceById(receiptId)).thenReturn(receiptEntity);
        when(corrections.save(any(ReceiptDraftCorrectionEntity.class)))
                .thenAnswer(
                        invocation -> {
                            ReceiptDraftCorrectionEntity entity = invocation.getArgument(0);
                            entity.setId(correctionId);
                            return entity;
                        });
        JpaReceiptDraftCorrectionRepository adapter =
                new JpaReceiptDraftCorrectionRepository(corrections, drafts, sessions, mapper);
        ReceiptSession receipt = new ReceiptSession();
        receipt.setId(receiptId);
        ReceiptDraft draft = new ReceiptDraft();
        draft.setId(draftId);
        draft.setReceipt(receipt);
        ReceiptDraftCorrection correction = new ReceiptDraftCorrection();
        correction.setDraft(draft);
        correction.setReceipt(receipt);
        correction.setUserId(UUID.fromString("53000000-0000-0000-0000-000000000004"));
        correction.setSourceVersion(1L);
        correction.setTargetVersion(2L);
        correction.setStatus("RECORDED");
        correction.setCorrectionsJson("[]");
        correction.setCreatedAt(now());

        ReceiptDraftCorrection saved = adapter.save(correction);

        assertEquals(correctionId, saved.getId());
        assertEquals("RECORDED", saved.getStatus());
    }

    private OffsetDateTime now() {
        return OffsetDateTime.of(2026, 8, 7, 12, 0, 0, 0, ZoneOffset.UTC);
    }
}
