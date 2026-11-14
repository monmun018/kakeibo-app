package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.ValidateTransactionCategoryCommand;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.Snapshot;
import kakeibo.contexts.receipt.application.ReceiptDraftCommandService.UpdateDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptDraftCommandService.UpdateDraftPatchCommand;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.domain.ReceiptCommand;
import kakeibo.contexts.receipt.domain.ReceiptCommandStatus;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrectionRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftItemRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRevisionRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository.LockedReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.sharedkernel.application.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.core.type.TypeReference;

@ExtendWith(MockitoExtension.class)
class ReceiptDraftCommandServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000011");
    private static final UUID RECEIPT_ID = UUID.fromString("00000000-0000-7000-8000-000000000012");
    private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-7000-8000-000000000013");

    @Mock private ReceiptRepository receiptRepo;
    @Mock private ReceiptDraftRepository receiptDrafts;
    @Mock private ReceiptDraftItemRepository draftItemRepo;
    @Mock private ReceiptDraftRevisionRepository draftRevisionRepo;
    @Mock private ReceiptCommandRepository commandRepo;
    @Mock private ReceiptUserEventCursorService cursorService;
    @Mock private ReceiptEventRepository receiptEventRepo;
    @Mock private ReceiptJsonCodec jsonCodec;
    @Mock private ReceiptDraftCorrectionRepository receiptDraftCorrections;
    @Mock private ReceiptSessionRepository receiptSessions;
    @Mock private TransactionCommands transactionCommands;
    @Mock private ReceiptAuditTrail auditTrail;
    @Mock private ReceiptResultMapper resultMapper;

    @InjectMocks private ReceiptDraftCommandService commands;

    @BeforeEach
    void setUpMocks() {
        Mockito.lenient()
                .when(commandRepo.findByOwnerIdAndIdempotencyKey(any(UUID.class), any(String.class)))
                .thenReturn(Optional.empty());
        Mockito.lenient()
                .when(commandRepo.tryInsertStarted(any(), any(), any(), any()))
                .thenReturn(true);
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
        Mockito.doThrow(new NotFoundException("Category not found"))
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
    void patchDraftRejectsWhenReceiptIsPosted() {
        UUID draftId = UUID.randomUUID();
        when(receiptRepo.lockReceiptWithDraft(RECEIPT_ID))
                .thenReturn(
                        Optional.of(
                                new LockedReceiptDraft(RECEIPT_ID, USER_ID, "POSTED", 1L, draftId, 1L)));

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
                .isInstanceOf(ReceiptConflictException.class)
                .hasMessageContaining("Cannot patch draft for receipt in state: POSTED");
    }

    @Test
    void patchDraftRejectsWhenReceiptIsCancelled() {
        UUID draftId = UUID.randomUUID();
        when(receiptRepo.lockReceiptWithDraft(RECEIPT_ID))
                .thenReturn(
                        Optional.of(
                                new LockedReceiptDraft(RECEIPT_ID, USER_ID, "CANCELLED", 1L, draftId, 1L)));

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
                .isInstanceOf(ReceiptConflictException.class)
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

        ReceiptCommand storedCmd = new ReceiptCommand();
        storedCmd.setOwnerId(USER_ID);
        storedCmd.setIdempotencyKey("idem-key-replay-1");
        storedCmd.setCommandType("PATCH_DRAFT");
        storedCmd.setRequestHash(requestHash);
        storedCmd.setStatus(ReceiptCommandStatus.SUCCEEDED);
        storedCmd.setStoredResponse("{\"json\":\"stored\"}");

        when(commandRepo.findByOwnerIdAndIdempotencyKey(USER_ID, "idem-key-replay-1"))
                .thenReturn(Optional.of(storedCmd));

        when(jsonCodec.read(
                        eq("{\"json\":\"stored\"}"),
                        any(TypeReference.class),
                        eq(null)))
                .thenReturn(snapshotMap);

        ReceiptDraft result = commands.patchDraft(RECEIPT_ID, USER_ID, 1L, patch, "idem-key-replay-1");

        assertThat(result.getVersion()).isEqualTo(2L);
        assertThat(result.getMerchantName()).isEqualTo("Lawson Old Snapshot");
        assertThat(result.getTotalAmount()).isEqualTo(new BigDecimal("1343.00"));
        verify(receiptDrafts, never()).findByReceiptId(any());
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
