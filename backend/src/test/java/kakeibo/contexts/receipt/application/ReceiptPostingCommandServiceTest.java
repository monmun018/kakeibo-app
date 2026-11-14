package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.DRAFT_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver.ImportedTransactionTarget;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand.SourceDetails;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.receipt.application.ReceiptPostingCommandService.ConfirmDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptPostingCommandService.ReceiptConfirmResult;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ObservationHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ScopeHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.TimerHandle;
import kakeibo.contexts.receipt.domain.ReceiptConfirmCommand;
import kakeibo.contexts.receipt.domain.ReceiptConfirmRequest;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrectionRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptPostingRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository.LockedReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReceiptPostingCommandServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000011");
    private static final UUID RECEIPT_ID = UUID.fromString("00000000-0000-7000-8000-000000000012");
    private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-7000-8000-000000000013");

    @Mock private ReceiptRepository receiptRepo;
    @Mock private ReceiptDraftRepository receiptDrafts;
    @Mock private ReceiptPostingRepository postingRepo;
    @Mock private ReceiptCommandRepository commandRepo;
    @Mock private ReceiptUserEventCursorService cursorService;
    @Mock private ReceiptEventRepository receiptEventRepo;
    @Mock private ImportedTransactionTargetResolver targetResolver;
    @Mock private TransactionCommands transactionCommands;
    @Mock private ReceiptJsonCodec jsonCodec;
    @Mock private ReceiptConfirmationRepository receiptConfirmations;
    @Mock private ReceiptSessionRepository receiptSessions;
    @Mock private ReceiptDraftCorrectionRepository receiptDraftCorrections;
    @Mock private ReceiptMetricsPort metrics;

    @InjectMocks private ReceiptPostingCommandService commands;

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
    void confirmReceiptRejectsWhenCurrencyIsMissing() {
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();

        when(commandRepo.findByOwnerIdAndIdempotencyKey(USER_ID, "idem-key-currency-null"))
                .thenReturn(Optional.empty());

        when(receiptRepo.lockReceiptWithDraft(RECEIPT_ID))
                .thenReturn(
                        Optional.of(
                                new LockedReceiptDraft(RECEIPT_ID, USER_ID, "REVIEW_READY", 1L, draftId, 1L)));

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

        when(commandRepo.findByOwnerIdAndIdempotencyKey(USER_ID, "idem-key-3"))
                .thenReturn(Optional.empty());

        when(receiptRepo.lockReceiptWithDraft(RECEIPT_ID))
                .thenReturn(
                        Optional.of(
                                new LockedReceiptDraft(RECEIPT_ID, USER_ID, "REVIEW_READY", 1L, draftId, 1L)));

        when(targetResolver.resolve(USER_ID, accountId, categoryId))
                .thenReturn(
                        new ImportedTransactionTarget(
                                accountId, Currency.USD, categoryId, CategoryType.EXPENSE));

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
