package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory.IdentityUserView;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.RegisterUploadCommand;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.RetryReceiptCommand;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.RetryReceiptResult;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService.UploadBinaryCommand;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort.JobQueuedEvent;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.contexts.receipt.domain.ReceiptState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReceiptUploadCommandServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000011");
    private static final UUID RECEIPT_ID = UUID.fromString("00000000-0000-7000-8000-000000000012");

    @Mock private ReceiptRepository receiptRepo;
    @Mock private ReceiptAssetRepository assetRepo;
    @Mock private ReceiptRunLeaseManager leaseManager;
    @Mock private ReceiptEventOutboxPort eventOutbox;
    @Mock private ReceiptUserEventCursorService cursorService;
    @Mock private ReceiptEventRepository receiptEventRepo;
    @Mock private ReceiptSessionRepository receiptSessions;
    @Mock private ReceiptJobRepository receiptJobs;
    @Mock private IdentityUserDirectory identityUsers;
    @Mock private ReceiptObjectStoragePort objectStorage;
    @Mock private ReceiptProcessingPolicy configuration;

    @InjectMocks private ReceiptUploadCommandService commands;

    @Test
    void registersValidatedUploadIntent() {
        when(configuration.maxFileSizeBytes()).thenReturn(10_000L);
        when(configuration.allowedContentTypes()).thenReturn(List.of("application/pdf"));
        when(configuration.awaitingUploadTtlMinutes()).thenReturn(15);
        when(identityUsers.findUserById(USER_ID))
                .thenReturn(Optional.of(new IdentityUserView(USER_ID, "JPY")));
        when(receiptSessions.save(any()))
                .thenAnswer(
                        invocation -> {
                            ReceiptSession session = invocation.getArgument(0);
                            session.setId(RECEIPT_ID);
                            return session;
                        });

        var result =
                commands.registerUpload(
                        new RegisterUploadCommand(USER_ID, "receipt.pdf", "application/pdf", 4));

        assertThat(result.receiptId()).isEqualTo(RECEIPT_ID);
        assertThat(result.receiptStatus()).isEqualTo(STATUS_AWAITING_UPLOAD);
        assertThat(result.upload().url()).isEqualTo("/receipts/" + RECEIPT_ID + "/binary");
        assertThat(result.expiresAt()).isAfter(OffsetDateTime.now());
    }

    @Test
    void storesBinaryAndSchedulesInitialQueuedAttempt() {
        byte[] bytes = "%PDF".getBytes(StandardCharsets.UTF_8);
        ReceiptSession session = awaitingUploadSession(bytes.length);
        when(receiptSessions.findOwnedForUpdate(RECEIPT_ID, USER_ID)).thenReturn(Optional.of(session));
        when(configuration.maxFileSizeBytes()).thenReturn(10_000L);
        when(configuration.allowedContentTypes()).thenReturn(List.of("application/pdf"));
        when(objectStorage.buildOriginalObjectKey(USER_ID, RECEIPT_ID, "receipt.pdf"))
                .thenReturn("receipts/original.pdf");
        when(receiptJobs.findMaxAttemptNo(RECEIPT_ID)).thenReturn(0);
        when(receiptJobs.save(any()))
                .thenAnswer(
                        invocation -> {
                            ReceiptProcessingJob requested = invocation.getArgument(0);
                            ReceiptProcessingJob persisted = new ReceiptProcessingJob();
                            persisted.setId(UUID.fromString("00000000-0000-7000-8000-000000000014"));
                            persisted.setReceipt(requested.getReceipt());
                            persisted.setAttemptNo(requested.getAttemptNo());
                            return persisted;
                        });

        var result =
                commands.uploadBinary(
                        new UploadBinaryCommand(USER_ID, RECEIPT_ID, "receipt.pdf", "application/pdf", bytes));

        assertThat(result.receiptStatus()).isEqualTo(STATUS_PROCESSING);
        assertThat(session.getObjectKey()).isEqualTo("receipts/original.pdf");
        ArgumentCaptor<ReceiptProcessingJob> jobCaptor =
                ArgumentCaptor.forClass(ReceiptProcessingJob.class);
        verify(receiptJobs).save(jobCaptor.capture());
        assertThat(jobCaptor.getValue().getJobStatus()).isEqualTo(JOB_QUEUED);
        assertThat(jobCaptor.getValue().getAttemptNo()).isEqualTo(1);
        ArgumentCaptor<JobQueuedEvent> eventCaptor = ArgumentCaptor.forClass(JobQueuedEvent.class);
        verify(eventOutbox).appendJobQueued(eventCaptor.capture());
        assertThat(eventCaptor.getValue().jobId())
                .isEqualTo(UUID.fromString("00000000-0000-7000-8000-000000000014"));
    }

    @Test
    void retriesEligibleFailureWithNextAttemptNumber() {
        ReceiptSession session = new ReceiptSession();
        session.setId(RECEIPT_ID);
        session.setUserId(USER_ID);
        session.setReceiptStatus(STATUS_FAILED);
        session.setRetryable(true);
        session.setObjectKey("receipts/original.pdf");
        when(receiptSessions.findOwnedForUpdate(RECEIPT_ID, USER_ID)).thenReturn(Optional.of(session));
        when(receiptJobs.findActive(RECEIPT_ID)).thenReturn(List.of());
        when(receiptJobs.findMaxAttemptNo(RECEIPT_ID)).thenReturn(2);
        when(receiptJobs.save(any()))
                .thenAnswer(
                        invocation -> {
                            ReceiptProcessingJob job = invocation.getArgument(0);
                            job.setId(UUID.fromString("00000000-0000-7000-8000-000000000015"));
                            return job;
                        });

        var result = commands.retryReceipt(new RetryReceiptCommand(USER_ID, RECEIPT_ID));

        assertThat(result.attemptNo()).isEqualTo(3);
        assertThat(session.getReceiptStatus()).isEqualTo(STATUS_PROCESSING);
        assertThat(session.getProcessingStage()).isEqualTo(STAGE_QUEUED);
        verify(eventOutbox).appendJobQueued(any());
    }

    @Test
    void retriesRedesignedReceiptSuccessfully() {
        Receipt receipt = new Receipt();
        receipt.setId(RECEIPT_ID);
        receipt.setOwnerId(USER_ID);
        receipt.setState(ReceiptState.FAILED);

        when(receiptRepo.findByIdForUpdate(RECEIPT_ID)).thenReturn(Optional.of(receipt));

        ReceiptRun retryRun = new ReceiptRun();
        retryRun.setId(UUID.randomUUID());
        retryRun.setReceiptId(RECEIPT_ID);
        retryRun.setAttempt(2);
        retryRun.setState(ReceiptRunState.QUEUED);

        when(leaseManager.supersedeWithRetryAttempt(RECEIPT_ID)).thenReturn(retryRun);

        ReceiptAsset asset = new ReceiptAsset();
        asset.setReceiptId(RECEIPT_ID);
        asset.setOrdinal(1);
        asset.setObjectKey("receipts/key.jpg");
        when(assetRepo.findByReceiptIdOrderByOrdinalAsc(RECEIPT_ID)).thenReturn(List.of(asset));

        RetryReceiptResult result =
                commands.retryReceipt(new RetryReceiptCommand(USER_ID, RECEIPT_ID));

        assertThat(result.receiptId()).isEqualTo(RECEIPT_ID);
        assertThat(result.receiptStatus()).isEqualTo(STATUS_PROCESSING);
        assertThat(result.attemptNo()).isEqualTo(2);
        verify(eventOutbox).appendJobQueued(any());
    }

    @Test
    void cancellingAnAlreadyCancelledReceiptDoesNotAppendAnotherEvent() {
        Receipt receipt = new Receipt();
        receipt.setId(RECEIPT_ID);
        receipt.setOwnerId(USER_ID);
        receipt.setState(ReceiptState.CANCELLED);
        when(receiptRepo.findByIdAndOwnerIdForUpdate(RECEIPT_ID, USER_ID))
                .thenReturn(Optional.of(receipt));

        assertThat(commands.cancelReceipt(RECEIPT_ID, USER_ID)).isSameAs(receipt);
        verifyNoInteractions(cursorService, receiptEventRepo);
    }

    @Test
    void cancelReceiptRejectsPostedReceipt() {
        Receipt receipt = new Receipt();
        receipt.setId(RECEIPT_ID);
        receipt.setOwnerId(USER_ID);
        receipt.setState(ReceiptState.POSTED);
        when(receiptRepo.findByIdAndOwnerIdForUpdate(RECEIPT_ID, USER_ID))
                .thenReturn(Optional.of(receipt));

        assertThatThrownBy(() -> commands.cancelReceipt(RECEIPT_ID, USER_ID))
                .isInstanceOf(ReceiptConflictException.class)
                .hasMessageContaining("Cannot cancel a receipt that is already posted");
    }

    private ReceiptSession awaitingUploadSession(long sizeBytes) {
        ReceiptSession session = new ReceiptSession();
        session.setId(RECEIPT_ID);
        session.setUserId(USER_ID);
        session.setReceiptStatus(STATUS_AWAITING_UPLOAD);
        session.setOriginalFileName("receipt.pdf");
        session.setOriginalContentType("application/pdf");
        session.setOriginalSizeBytes(sizeBytes);
        session.setAwaitingUploadExpiresAt(OffsetDateTime.now().plusMinutes(10));
        return session;
    }
}
