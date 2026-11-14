package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.DRAFT_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory.IdentityUserView;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand.SourceDetails;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.ValidateTransactionCategoryCommand;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.Snapshot;
import kakeibo.contexts.receipt.application.ReceiptCommandService.ConfirmDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.ReceiptConfirmResult;
import kakeibo.contexts.receipt.application.ReceiptCommandService.RegisterUploadCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.RetryReceiptCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.UpdateDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.UpdateDraftPatchCommand;
import kakeibo.contexts.receipt.application.ReceiptCommandService.UploadBinaryCommand;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort.JobQueuedEvent;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ObservationHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ScopeHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.TimerHandle;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptConfirmCommand;
import kakeibo.contexts.receipt.domain.ReceiptConfirmRequest;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrectionRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftItemJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftRevisionJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptEventJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptEvidenceJpaRepository;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import kakeibo.sharedkernel.application.NotFoundException;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.type.TypeReference;

@ExtendWith(MockitoExtension.class)
class ReceiptCommandServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000011");
    private static final UUID RECEIPT_ID = UUID.fromString("00000000-0000-7000-8000-000000000012");
    private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-7000-8000-000000000013");

    @Mock private ReceiptSessionRepository receiptSessions;
    @Mock private ReceiptJobRepository receiptJobs;
    @Mock private ReceiptDraftRepository receiptDrafts;
    @Mock private ReceiptDraftCorrectionRepository receiptDraftCorrections;
    @Mock private ReceiptConfirmationRepository receiptConfirmations;
    @Mock private IdentityUserDirectory identityUsers;
    @Mock private TransactionCommands transactionCommands;
    @Mock private MonthlySnapshotCommandService monthlyReports;
    @Mock private ReceiptObjectStoragePort objectStorage;
    @Mock private ReceiptProcessingPolicy configuration;
    @Mock private ReceiptEventOutboxPort eventOutbox;
    @Mock private ReceiptMetricsPort metrics;
    @Mock private ReceiptResultMapper resultMapper;
    @Mock private ReceiptAuditTrail auditTrail;
    @Mock private ReceiptJsonCodec jsonCodec;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private ReceiptUserEventCursorService cursorService;

    @Mock
    private ReceiptEventJpaRepository
            receiptEventRepo;

    @Mock private ReceiptRepository receiptRepo;

    @Mock
    private ReceiptDraftJpaRepository
            redesignedDraftRepo;

    @Mock
    private ReceiptDraftItemJpaRepository
            draftItemRepo;

    @Mock
    private ReceiptDraftRevisionJpaRepository
            draftRevisionRepo;

    @Mock
    private ReceiptEvidenceJpaRepository
            evidenceRepo;

    @Mock private ReceiptAssetRepository assetRepo;

    @Mock private ReceiptRunLeaseManager leaseManager;

    @Mock private EntityManager entityManager;

    @InjectMocks private ReceiptCommandService commands;

    @BeforeEach
    void setUpMocks() {
        Mockito.lenient()
                .when(
                        jdbcTemplate.queryForList(
                                ArgumentMatchers.contains("receipt_commands"),
                                any(UUID.class),
                                any(String.class)))
                .thenReturn(List.of());
        Mockito.lenient()
                .when(
                        jdbcTemplate.update(
                                ArgumentMatchers.contains("receipt_commands"), any(), any(), any()))
                .thenReturn(1);
        Mockito.lenient()
                .when(
                        jdbcTemplate.update(
                                ArgumentMatchers.contains("UPDATE receipt_commands"),
                                any(),
                                any(),
                                any()))
                .thenReturn(1);
    }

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
    void updatesDraftAgainstExpectedVersionAndRefreshesReceiptPreview() {
        ReceiptSession session = reviewSession();
        ReceiptDraft draft = draft(session);
        draft.setVersion(2L);
        ReceiptDraftResult mapped = Mockito.mock(ReceiptDraftResult.class);
        Snapshot snapshot = Mockito.mock(Snapshot.class);
        UUID categoryId = UUID.fromString("00000000-0000-7000-8000-000000000018");
        when(receiptDrafts.findForUpdate(DRAFT_ID, USER_ID)).thenReturn(Optional.of(draft));
        when(auditTrail.snapshot(draft)).thenReturn(snapshot);
        when(receiptDrafts.saveAndFlush(draft)).thenReturn(draft);
        when(auditTrail.diff(snapshot, draft)).thenReturn(List.of());
        when(resultMapper.toDraftResult(draft)).thenReturn(mapped);

        ReceiptDraftResult result =
                commands.updateDraft(
                        new UpdateDraftCommand(
                                USER_ID,
                                DRAFT_ID,
                                2L,
                                "New Store",
                                null,
                                null,
                                null,
                                null,
                                new BigDecimal("1200"),
                                categoryId,
                                null));

        assertThat(result).isSameAs(mapped);
        assertThat(draft.getMerchantName()).isEqualTo("New Store");
        assertThat(draft.getTotal()).isEqualByComparingTo("1200");
        assertThat(session.getMerchantPreview()).isEqualTo("New Store");
        assertThat(session.getTotalPreview()).isEqualByComparingTo("1200");
        assertThat(draft.getCategoryId()).isEqualTo(categoryId);
        verify(transactionCommands)
                .validateCategory(new ValidateTransactionCategoryCommand(USER_ID, categoryId));
        verify(receiptSessions).save(session);
    }

    @Test
    void rejectsAnUnownedDraftCategoryBeforePersistingTheDraftOrReceiptPreview() {
        ReceiptSession session = reviewSession();
        ReceiptDraft draft = draft(session);
        draft.setVersion(2L);
        UUID categoryId = UUID.fromString("00000000-0000-7000-8000-000000000018");
        when(receiptDrafts.findForUpdate(DRAFT_ID, USER_ID)).thenReturn(Optional.of(draft));
        when(auditTrail.snapshot(draft)).thenReturn(Mockito.mock(Snapshot.class));
        Mockito.doThrow(
                        new NotFoundException("Category not found"))
                .when(transactionCommands)
                .validateCategory(new ValidateTransactionCategoryCommand(USER_ID, categoryId));

        assertThatThrownBy(
                        () ->
                                commands.updateDraft(
                                        new UpdateDraftCommand(
                                                USER_ID,
                                                DRAFT_ID,
                                                2L,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                categoryId,
                                                null)))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Category not found");

        assertThat(draft.getCategoryId()).isNull();
        verify(receiptDrafts, never()).saveAndFlush(any());
        verify(receiptSessions, never()).save(any());
    }

    @Test
    void confirmsDraftThroughLedgerTransactionCommands() {
        UUID accountId = UUID.fromString("00000000-0000-7000-8000-000000000016");
        UUID transactionId = UUID.fromString("00000000-0000-7000-8000-000000000017");
        ReceiptSession session = reviewSession();
        ReceiptDraft draft = draft(session);
        draft.setVersion(3L);
        TimerHandle timer = Mockito.mock(TimerHandle.class);
        ObservationHandle observation = Mockito.mock(ObservationHandle.class);
        ScopeHandle scope = Mockito.mock(ScopeHandle.class);
        when(metrics.startTimer()).thenReturn(timer);
        when(metrics.openConfirmObservation(null, DRAFT_ID)).thenReturn(observation);
        when(observation.openScope()).thenReturn(scope);
        when(receiptConfirmations.findForUpdate(USER_ID, "receipt-key")).thenReturn(Optional.empty());
        when(receiptConfirmations.save(any()))
                .thenAnswer(invocation -> invocation.getArgument(0, ReceiptConfirmRequest.class));
        when(receiptDrafts.findForUpdate(DRAFT_ID, USER_ID)).thenReturn(Optional.of(draft));
        when(transactionCommands.recordCategorizedImportedTransaction(any())).thenReturn(transactionId);
        when(jsonCodec.write(any())).thenReturn("{}");

        ReceiptConfirmResult result =
                commands.confirmDraft(
                        new ConfirmDraftCommand(
                                USER_ID, DRAFT_ID, "receipt-key", 3L, accountId, null, "{merchant}", null));

        assertThat(result.transactionId()).isEqualTo(transactionId);
        assertThat(session.getReceiptStatus()).isEqualTo(STATUS_CONFIRMED);
        assertThat(session.getConfirmedTransactionId()).isEqualTo(transactionId);
        assertThat(draft.getDraftStatus()).isEqualTo(DRAFT_CONFIRMED);
        ArgumentCaptor<RecordCategorizedImportedTransactionCommand> commandCaptor =
                ArgumentCaptor.forClass(RecordCategorizedImportedTransactionCommand.class);
        verify(transactionCommands).recordCategorizedImportedTransaction(commandCaptor.capture());
        RecordCategorizedImportedTransactionCommand command = commandCaptor.getValue();
        assertThat(command.userId()).isEqualTo(USER_ID);
        assertThat(command.accountId()).isEqualTo(accountId);
        assertThat(command.categoryId()).isNull();
        assertThat(command.amount()).isEqualByComparingTo("1200");
        assertThat(command.transactionDate()).isEqualTo(LocalDate.of(2026, 8, 9));
        assertThat(command.counterpartyName()).isEqualTo("Mercari");
        assertThat(command.note()).isEqualTo("Mercari");
        assertThat(command.userEdited()).isFalse();
        assertThat(command.idempotencyKey()).isNull();
        assertThat(command.acceptedAt()).isNotNull();
        SourceDetails source = command.source();
        assertThat(source.sourceType()).isEqualTo("receipt");
        assertThat(source.provider()).isEqualTo("receipt_ocr");
        assertThat(source.providerAccountRef()).isNull();
        assertThat(source.providerTransactionId()).isEqualTo(RECEIPT_ID.toString());
        assertThat(source.providerPendingId()).isNull();
        assertThat(source.importSessionId()).isNull();
        assertThat(source.sourceFileHash()).isNull();
        assertThat(source.sourceRowHash()).isEqualTo(DRAFT_ID.toString());
        assertThat(source.dedupeKey()).isEqualTo(RECEIPT_ID + ":" + DRAFT_ID);
        assertThat(source.rawPayloadJson()).isNull();
        assertThat(source.firstSeenAt()).isEqualTo(command.acceptedAt());
        assertThat(source.lastSeenAt()).isEqualTo(command.acceptedAt());
        verify(receiptDraftCorrections)
                .updateCorrectionStatus(eq(DRAFT_ID), eq("RECORDED"), eq("CONFIRMED"), any());
        verify(receiptSessions).save(session);
        verify(receiptDrafts).save(draft);
    }

    @Test
    void retriesRedesignedReceiptSuccessfully() {
        Receipt receipt = new Receipt();
        receipt.setId(RECEIPT_ID);
        receipt.setOwnerId(USER_ID);
        receipt.setState(ReceiptState.FAILED);

        when(receiptRepo.findById(RECEIPT_ID)).thenReturn(Optional.of(receipt));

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

        ReceiptCommandService.RetryReceiptResult result =
                commands.retryReceipt(new ReceiptCommandService.RetryReceiptCommand(USER_ID, RECEIPT_ID));

        Assertions.assertThat(result.receiptId()).isEqualTo(RECEIPT_ID);
        Assertions.assertThat(result.receiptStatus()).isEqualTo(STATUS_PROCESSING);
        Assertions.assertThat(result.attemptNo()).isEqualTo(2);
        verify(eventOutbox).appendJobQueued(any());
    }

    @Test
    void patchDraftRejectsWhenReceiptIsPosted() {
        UUID draftId = UUID.randomUUID();
        when(jdbcTemplate.queryForList(
                        ArgumentMatchers.contains("FOR UPDATE"), eq(RECEIPT_ID)))
                .thenReturn(
                        List.of(
                                Map.of(
                                        "id",
                                        RECEIPT_ID,
                                        "owner_id",
                                        USER_ID,
                                        "state",
                                        "POSTED",
                                        "version",
                                        1L,
                                        "draft_id",
                                        draftId,
                                        "draft_version",
                                        1L)));

        UpdateDraftPatchCommand patch =
                new UpdateDraftPatchCommand(
                        Set.of("merchantName"),
                        "New Store",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);

        assertThatThrownBy(() -> commands.patchDraft(RECEIPT_ID, USER_ID, 1L, patch, "idem-key-1"))
                .isInstanceOf(ReceiptCommandService.ReceiptConflictException.class)
                .hasMessageContaining("Cannot patch draft for receipt in state: POSTED");
    }

    @Test
    void patchDraftRejectsWhenReceiptIsCancelled() {
        UUID draftId = UUID.randomUUID();
        when(jdbcTemplate.queryForList(
                        ArgumentMatchers.contains("FOR UPDATE"), eq(RECEIPT_ID)))
                .thenReturn(
                        List.of(
                                Map.of(
                                        "id",
                                        RECEIPT_ID,
                                        "owner_id",
                                        USER_ID,
                                        "state",
                                        "CANCELLED",
                                        "version",
                                        1L,
                                        "draft_id",
                                        draftId,
                                        "draft_version",
                                        1L)));

        UpdateDraftPatchCommand patch =
                new UpdateDraftPatchCommand(
                        Set.of("merchantName"),
                        "New Store",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);

        assertThatThrownBy(() -> commands.patchDraft(RECEIPT_ID, USER_ID, 1L, patch, "idem-key-2"))
                .isInstanceOf(ReceiptCommandService.ReceiptConflictException.class)
                .hasMessageContaining("Cannot patch draft for receipt in state: CANCELLED");
    }

    @Test
    void patchDraftReplaysStoredSnapshotWhenKeyReused() {
        UpdateDraftPatchCommand patch =
                new UpdateDraftPatchCommand(
                        "Lawson",
                        LocalDate.of(2026, 9, 11),
                        "JPY",
                        new BigDecimal("1343.00"),
                        null,
                        null,
                        null,
                        null);

        when(jsonCodec.write(patch)).thenReturn("{\"merchantName\":\"Lawson\"}");

        String requestHash;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String input =
                    String.format("PATCH_DRAFT|%s|%d|%s", RECEIPT_ID, 1L, "{\"merchantName\":\"Lawson\"}");
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            requestHash = Base64.getUrlEncoder().withoutPadding().encodeToString(hashBytes);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        Map<String, Object> snapshotMap = new LinkedHashMap<>();
        snapshotMap.put("receiptId", RECEIPT_ID.toString());
        snapshotMap.put("draftId", DRAFT_ID.toString());
        snapshotMap.put("version", 2L);
        snapshotMap.put("merchantName", "Lawson Old Snapshot");
        snapshotMap.put("currency", "JPY");
        snapshotMap.put("totalAmount", "1343.00");
        snapshotMap.put("transactionDate", "2026-09-11");

        when(jdbcTemplate.queryForList(
                        ArgumentMatchers.contains("receipt_commands"),
                        eq(USER_ID),
                        eq("idem-key-replay-1")))
                .thenReturn(
                        List.of(
                                Map.of(
                                        "status",
                                        "SUCCEEDED",
                                        "command_type",
                                        "PATCH_DRAFT",
                                        "request_hash",
                                        requestHash,
                                        "stored_response",
                                        "{\"json\":\"stored\"}")));

        when(jsonCodec.read(
                        eq("{\"json\":\"stored\"}"),
                        any(TypeReference.class),
                        eq(null)))
                .thenReturn(snapshotMap);

        ReceiptDraft result = commands.patchDraft(RECEIPT_ID, USER_ID, 1L, patch, "idem-key-replay-1");

        assertThat(result.getVersion()).isEqualTo(2L);
        assertThat(result.getMerchantName()).isEqualTo("Lawson Old Snapshot");
        assertThat(result.getTotalAmount()).isEqualTo(new BigDecimal("1343.00"));
        verify(redesignedDraftRepo, never()).findByReceiptId(any());
    }

    @Test
    void confirmReceiptRejectsWhenCurrencyIsMissing() {
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();

        when(jdbcTemplate.queryForList(
                        ArgumentMatchers.contains("receipt_commands"),
                        eq(USER_ID),
                        eq("idem-key-currency-null")))
                .thenReturn(List.of());

        when(jdbcTemplate.queryForList(
                        ArgumentMatchers.contains("FOR UPDATE"), eq(RECEIPT_ID)))
                .thenReturn(
                        List.of(
                                Map.of(
                                        "id",
                                        RECEIPT_ID,
                                        "owner_id",
                                        USER_ID,
                                        "state",
                                        "REVIEW_READY",
                                        "version",
                                        1L,
                                        "draft_id",
                                        draftId,
                                        "draft_version",
                                        1L)));

        ReceiptConfirmCommand command =
                new ReceiptConfirmCommand(
                        "Lawson",
                        LocalDate.now(),
                        null,
                        new BigDecimal("1000.00"),
                        accountId,
                        categoryId,
                        "Snacks");

        assertThatThrownBy(
                        () ->
                                commands.confirmReceipt(RECEIPT_ID, USER_ID, 1L, command, "idem-key-currency-null"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Currency is required");
    }

    @Test
    void confirmReceiptRejectsWhenAccountCurrencyMismatchesSnapshot() {
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();

        // Fast-path idempotency check returns empty
        when(jdbcTemplate.queryForList(
                        ArgumentMatchers.contains("receipt_commands"),
                        eq(USER_ID),
                        eq("idem-key-3")))
                .thenReturn(List.of());

        // Row lock returns REVIEW_READY receipt and draft
        when(jdbcTemplate.queryForList(
                        ArgumentMatchers.contains("FOR UPDATE"), eq(RECEIPT_ID)))
                .thenReturn(
                        List.of(
                                Map.of(
                                        "id",
                                        RECEIPT_ID,
                                        "owner_id",
                                        USER_ID,
                                        "state",
                                        "REVIEW_READY",
                                        "version",
                                        1L,
                                        "draft_id",
                                        draftId,
                                        "draft_version",
                                        1L)));

        // Account check returns currency "USD"
        when(jdbcTemplate.queryForList(
                        ArgumentMatchers.contains("SELECT currency FROM accounts"),
                        eq(accountId),
                        eq(USER_ID)))
                .thenReturn(List.of(Map.of("currency", "USD")));

        ReceiptConfirmCommand command =
                new ReceiptConfirmCommand(
                        "Lawson",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("1000.00"),
                        accountId,
                        categoryId,
                        "Snacks");

        assertThatThrownBy(
                        () -> commands.confirmReceipt(RECEIPT_ID, USER_ID, 1L, command, "idem-key-3"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Currency mismatch between receipt snapshot (JPY) and account (USD)");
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

    private ReceiptSession reviewSession() {
        ReceiptSession session = new ReceiptSession();
        session.setId(RECEIPT_ID);
        session.setUserId(USER_ID);
        session.setReceiptStatus(STATUS_READY_FOR_REVIEW);
        return session;
    }

    private ReceiptDraft draft(ReceiptSession session) {
        ReceiptDraft draft = new ReceiptDraft();
        draft.setId(DRAFT_ID);
        draft.setReceipt(session);
        draft.setMerchantName("Mercari");
        draft.setPurchasedAt(LocalDate.of(2026, 8, 9));
        draft.setCurrency("JPY");
        draft.setSubtotal(new BigDecimal("1200"));
        draft.setTax(BigDecimal.ZERO);
        draft.setTotal(new BigDecimal("1200"));
        draft.setItemsJson("[]");
        draft.setWarningsJson("[]");
        return draft;
    }
}
