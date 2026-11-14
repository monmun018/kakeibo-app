package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.ReceiptExtractionResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.WarningResult;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftItemRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptEvidenceRepository;
import kakeibo.contexts.receipt.domain.ReceiptExtractionRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Guards the warning contract between extraction persistence and receipt query projections. */
class ReceiptWarningPersistenceTest {

    private final ReceiptJsonCodec codec = new ReceiptJsonCodec(new ObjectMapper());
    private final ReceiptResultMapper mapper = new ReceiptResultMapper(codec);

    @Test
    void finalizingExtractionPersistsStructuredWarningsVisibleInBothProjections() {
        UUID receiptId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        Receipt receipt = new Receipt();
        receipt.setId(receiptId);
        receipt.setState(ReceiptState.PROCESSING);
        ReceiptRun run = new ReceiptRun();
        run.setId(runId);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ReceiptRepository receipts = mock(ReceiptRepository.class);
        ReceiptRunRepository runs = mock(ReceiptRunRepository.class);
        ReceiptDraftRepository drafts = mock(ReceiptDraftRepository.class);
        when(jdbc.queryForList(anyString(), eq(receiptId)))
                .thenReturn(
                        List.of(
                                Map.of(
                                        "receipt_state",
                                        "PROCESSING",
                                        "run_state",
                                        "RUNNING",
                                        "lease_token",
                                        "current-lease",
                                        "lease_expires_at",
                                        OffsetDateTime.now().plusHours(1),
                                        "active_run_id",
                                        runId,
                                        "owner_id",
                                        UUID.randomUUID(),
                                        "receipt_version",
                                        1L)));
        when(receipts.findById(receiptId)).thenReturn(Optional.of(receipt));
        when(runs.findById(runId)).thenReturn(Optional.of(run));
        ReceiptOrchestrationWorker worker =
                new ReceiptOrchestrationWorker(
                        jdbc,
                        receipts,
                        runs,
                        mock(ReceiptExtractionRepository.class),
                        mock(ReceiptEvidenceRepository.class),
                        drafts,
                        mock(ReceiptDraftItemRepository.class),
                        mock(ReceiptEventRepository.class),
                        mock(ReceiptUserEventCursorService.class),
                        codec);

        worker.finalizeRun(
                receiptId,
                "current-lease",
                new ReceiptExtractionResult(
                        "ppocr+catboost-kie",
                        "2.0",
                        null,
                        null,
                        "JPY",
                        null,
                        List.of(),
                        List.of(),
                        List.of(
                                "UNSUPPORTED_LOCALE: Unsupported locale vi-VN",
                                "NEEDS_REVIEW: Low confidence: check total",
                                "Could not read: merchant name"),
                        "Hóa đơn",
                        "{}"));

        ArgumentCaptor<ReceiptDraft> saved = ArgumentCaptor.forClass(ReceiptDraft.class);
        verify(drafts).save(saved.capture());
        ReceiptDraft draft = saved.getValue();
        List<WarningResult> expected =
                List.of(
                        new WarningResult("UNSUPPORTED_LOCALE", "Unsupported locale vi-VN"),
                        new WarningResult("NEEDS_REVIEW", "Low confidence: check total"),
                        new WarningResult(null, "Could not read: merchant name"));
        assertThat(
                        codec.read(
                                draft.getValidationWarnings(),
                                new TypeReference<List<WarningResult>>() {},
                                List.of()))
                .containsExactlyElementsOf(expected);
        assertThat(mapper.toDraftResult(receipt, draft, List.of()).warnings())
                .containsExactlyElementsOf(expected);
        assertThat(mapper.toReceiptDetail(receipt, null, draft, run, null, null).warnings())
                .containsExactlyElementsOf(expected);
    }

    @Test
    void projectsPreviouslyPersistedStringWarningsWithoutLosingCodesOrMessageColons() {
        assertThat(
                        mapper.readWarnings(
                                """
                                ["UNSUPPORTED_LOCALE: Unsupported locale vi-VN",
                                 "NEEDS_REVIEW: Low confidence: check total",
                                 "Could not read: merchant name", "Uncoded warning"]
                                """))
                .containsExactly(
                        new WarningResult("UNSUPPORTED_LOCALE", "Unsupported locale vi-VN"),
                        new WarningResult("NEEDS_REVIEW", "Low confidence: check total"),
                        new WarningResult(null, "Could not read: merchant name"),
                        new WarningResult(null, "Uncoded warning"));
    }

    @Test
    void preservesAlreadyStructuredWarnings() {
        assertThat(
                        mapper.readWarnings(
                                """
                                [{"code":"NEEDS_REVIEW","message":"Low confidence: check total"},
                                 {"code":null,"message":"Uncoded warning"}]
                                """))
                .containsExactly(
                        new WarningResult("NEEDS_REVIEW", "Low confidence: check total"),
                        new WarningResult(null, "Uncoded warning"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "[]", "null", "broken json", "{}"})
    void absentOrUnreadableWarningsProjectAsAnEmptyList(String json) {
        assertThat(mapper.readWarnings(json)).isEmpty();
    }
}
