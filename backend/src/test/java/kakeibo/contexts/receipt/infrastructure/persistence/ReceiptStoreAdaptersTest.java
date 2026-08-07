package kakeibo.contexts.receipt.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import org.junit.jupiter.api.Test;

class ReceiptStoreAdaptersTest {

  @Test
  void sessionStoreReturnsDatabaseGeneratedIdentity() {
    ReceiptSessionRepository repository = mock(ReceiptSessionRepository.class);
    ReceiptPersistenceMapper mapper = new ReceiptPersistenceMapper();
    UUID generatedId = UUID.fromString("51000000-0000-0000-0000-000000000001");
    when(repository.save(any(ReceiptSessionEntity.class)))
        .thenAnswer(
            invocation -> {
              ReceiptSessionEntity entity = invocation.getArgument(0);
              entity.setId(generatedId);
              return entity;
            });
    JpaReceiptSessionStore store = new JpaReceiptSessionStore(repository, mapper);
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
  void jobStoreMapsLockedJobToFrameworkFreeState() {
    ReceiptProcessingJobRepository jobs = mock(ReceiptProcessingJobRepository.class);
    ReceiptSessionRepository sessions = mock(ReceiptSessionRepository.class);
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
    JpaReceiptJobStore store = new JpaReceiptJobStore(jobs, sessions, mapper);

    ReceiptProcessingJob locked = store.findForUpdate(jobId).orElseThrow();

    assertEquals(jobId, locked.getId());
    assertEquals(receiptId, locked.getReceiptId());
    assertEquals("QUEUED", locked.getJobStatus());
  }

  private OffsetDateTime now() {
    return OffsetDateTime.of(2026, 8, 7, 12, 0, 0, 0, ZoneOffset.UTC);
  }
}
