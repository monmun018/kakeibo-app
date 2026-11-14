package kakeibo.contexts.imports.mufg.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.imports.domain.source.BankSourceMode;
import kakeibo.contexts.imports.mufg.application.MufgImportService.MufgCommitItemRequest;
import kakeibo.contexts.imports.mufg.application.MufgImportService.TrustedPreviewRow;
import kakeibo.contexts.imports.mufg.domain.MufgCsvPreviewItem;
import org.junit.jupiter.api.Test;

class MufgPreviewTokenCodecTest {

    private final MufgPreviewTokenCodec codec =
            new MufgPreviewTokenCodec("test-token-secret-with-sufficient-length-32-bytes");

    @Test
    void signsAndRestoresTrustedPreviewRowsAndRejectsSubjectMismatch() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        TrustedPreviewRow row =
                new TrustedPreviewRow(
                        "row-1",
                        "hash-1",
                        "2026-07-02",
                        "デビット１",
                        "スイカ",
                        "スイカ",
                        "1000",
                        "振替支払い",
                        "99418",
                        "1000",
                        null,
                        null,
                        "expense",
                        "expense",
                        null,
                        null);

        String token =
                codec.generatePreviewToken(
                        "prev-1", userId, accountId, BankSourceMode.STRICT, 1, List.of(row));

        Map<String, TrustedPreviewRow> restored =
                codec.validateAndRestorePreview(token, userId, accountId, BankSourceMode.STRICT);
        assertThat(restored).containsOnlyKeys("row-1");
        assertThat(restored.get("row-1").rowHash()).isEqualTo("hash-1");

        assertThatThrownBy(
                        () ->
                                codec.validateAndRestorePreview(
                                        token, UUID.randomUUID(), accountId, BankSourceMode.STRICT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PREVIEW_TOKEN_INVALID: Token subject mismatch");
    }

    @Test
    void derivesOrderIndependentReservationOwnerForSameCommitBatch() {
        MufgCommitItemRequest item1 =
                new MufgCommitItemRequest(
                        "row-1",
                        "hash-1",
                        "expense",
                        null,
                        null,
                        "note-1",
                        new MufgCsvPreviewItem.BankFields(
                                LocalDate.of(2026, 7, 2),
                                "デビット1",
                                "スイカ",
                                "スイカ",
                                new BigDecimal("1000"),
                                "振替支払い",
                                new BigDecimal("99418")));
        MufgCommitItemRequest item2 =
                new MufgCommitItemRequest(
                        "row-2",
                        "hash-2",
                        "expense",
                        null,
                        null,
                        "note-2",
                        new MufgCsvPreviewItem.BankFields(
                                LocalDate.of(2026, 7, 3),
                                "デビット2",
                                "ローソン",
                                "ローソン",
                                new BigDecimal("500"),
                                "振替支払い",
                                new BigDecimal("98918")));

        String ownerA = codec.deriveReservationOwner("token-1", "SKIP", List.of(item1, item2));
        String ownerB = codec.deriveReservationOwner("token-1", "SKIP", List.of(item2, item1));

        assertThat(ownerA).isEqualTo(ownerB);
    }
}
