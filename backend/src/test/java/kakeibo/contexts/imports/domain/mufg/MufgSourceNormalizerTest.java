package kakeibo.contexts.imports.domain.mufg;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MufgSourceNormalizerTest {

    private final MufgSourceNormalizer canonicalizer = new MufgSourceNormalizer();

    @Test
    void normalizesNfkcAndCollapsesWhitespace() {
        String summary = " デビット１ ";
        String details = "５９０５５９　　スイカ　ケイタイ ";

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        summary,
                        details,
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "some memo",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "590559 スイカ ケイタイ");

        String canonicalJson = canonicalizer.toCanonicalJson(row);
        assertThat(canonicalJson).contains("\"summary\":\"デビット1\"");
        assertThat(canonicalJson).contains("\"details\":\"590559 スイカ ケイタイ\"");
        assertThat(canonicalJson).contains("\"paymentAmount\":\"1000\"");
        assertThat(canonicalJson).contains("\"depositAmount\":null");
        assertThat(canonicalJson).contains("\"runningBalance\":\"99418\"");
        assertThat(canonicalJson).doesNotContain("some memo");

        String hash1 = canonicalizer.computeRowHash(row);
        assertThat(hash1).hasSize(64);

        // Changing memo or row number does not change hash
        MufgCsvRow rowDifferentMemo =
                new MufgCsvRow(
                        99,
                        LocalDate.of(2026, 7, 2),
                        summary,
                        details,
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "another memo",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "590559 スイカ ケイタイ");
        String hash2 = canonicalizer.computeRowHash(rowDifferentMemo);
        assertThat(hash2).isEqualTo(hash1);
    }

    @Test
    void rowHashChangesWhenFinancialFieldsChange() {
        MufgCsvRow base =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット1",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        null,
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        String baseHash = canonicalizer.computeRowHash(base);

        // Date change
        MufgCsvRow changedDate =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 3),
                        "デビット1",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        null,
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");
        assertThat(canonicalizer.computeRowHash(changedDate)).isNotEqualTo(baseHash);

        // Amount change
        MufgCsvRow changedAmount =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット1",
                        "スイカ",
                        new BigDecimal("2000"),
                        null,
                        new BigDecimal("99418"),
                        null,
                        null,
                        "振替支払い",
                        new BigDecimal("2000"),
                        "expense",
                        "スイカ");
        assertThat(canonicalizer.computeRowHash(changedAmount)).isNotEqualTo(baseHash);
    }

    @Test
    void computesDeterministicDocumentId() {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID accountId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        short providerCode = 101;
        String rowHash = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

        String docId1 = canonicalizer.computeDocumentId(userId, accountId, providerCode, rowHash);
        String docId2 = canonicalizer.computeDocumentId(userId, accountId, providerCode, rowHash);

        assertThat(docId1).hasSize(64);
        assertThat(docId1).isEqualTo(docId2);

        String docIdOtherUser =
                canonicalizer.computeDocumentId(UUID.randomUUID(), accountId, providerCode, rowHash);
        assertThat(docIdOtherUser).isNotEqualTo(docId1);
    }
}
