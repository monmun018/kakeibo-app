package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.EvidenceResult;
import org.junit.jupiter.api.Test;

class ReceiptFieldMatcherTest {

    @Test
    void extractsSpacedJapaneseDateAndRejectsReceiptNumbers() {
        assertThat(ReceiptFieldMatcher.extractValidDate("2026年 11月 25日 (水) 11:36TM"))
                .contains(LocalDate.of(2026, 11, 25));
        assertThat(ReceiptFieldMatcher.extractValidDate("2026/11/5"))
                .contains(LocalDate.of(2026, 11, 5));
        assertThat(ReceiptFieldMatcher.extractValidDate("レシートNo:0029-02-8031-00009922")).isEmpty();
        assertThat(ReceiptFieldMatcher.extractValidDate("レシ-トNo:0000-00-0000-00000001")).isEmpty();
        assertThat(ReceiptFieldMatcher.extractValidDate("登銀番号:T1-0000-0000-0000")).isEmpty();
        assertThat(ReceiptFieldMatcher.extractValidDate("TEL.042-729-3199")).isEmpty();
        assertThat(ReceiptFieldMatcher.extractValidDate("2026-02-30")).isEmpty();
    }

    @Test
    void keepsTimestampSeparateFromPhoneNumbers() {
        assertThat(ReceiptFieldMatcher.detectPurchaseDate("2026-11-25 11:36\n返品期限 2026/12/02"))
                .isEqualTo(LocalDate.of(2026, 11, 25));
        assertThat(ReceiptFieldMatcher.extractValidDate("2026-11-25 9:15"))
                .contains(LocalDate.of(2026, 11, 25));
        assertThat(ReceiptFieldMatcher.isDateNoiseLine("042 ー 729 ー 3199")).isTrue();
    }

    @Test
    void distinguishesContactLabelsFromMerchantNames() {
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("WHITE LILY 駅前店")).isFalse();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("HOTEL SAKURA")).isFalse();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("T E L：03-0123-4567")).isTrue();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("FAX: 0312345678")).isTrue();
    }

    @Test
    void recognizesPartTimeAdsWithoutRejectingDepartmentStores() {
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("パートさん大歓迎")).isTrue();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("パ ｰ ト：てすと")).isTrue();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("さくらデパート")).isFalse();
    }

    @Test
    void prioritizesPurchaseDateOverReturnDeadline() {
        String text =
                """
                みどりマート 中央店
                返品期限 2026/12/02 まで
                レシートNo:0029-02-8031-00009922
                2026年 11月 25日 (水) 18:42
                合計 ¥800
                """;
        assertThat(ReceiptFieldMatcher.detectPurchaseDate(text))
                .isEqualTo(LocalDate.of(2026, 11, 25));
    }

    @Test
    void skipsHeaderNoiseWhenDetectingMerchant() {
        String text =
                """
                RR 領収書
                領 収 書
                サクラドラッグ
                サクラドラッグ駅前店
                登録番号:T1-0000-0000-0000
                TEL.03-0123-4567
                2026年 11月 25日 (水) 11:36TM
                """;
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("RR 領収書")).isTrue();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("合計 ¥1,280")).isTrue();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("TOTAL MARKET")).isFalse();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("登銀番号:T1-0000-0000-0000")).isTrue();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("採用担当:たなかたろう")).isTrue();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("採用 担 当 : てすと")).isTrue();
        assertThat(ReceiptFieldMatcher.isMerchantNoiseLine("レシ-トNo:0000-00-0000-00000001")).isTrue();
        assertThat(ReceiptFieldMatcher.detectMerchant(text)).isEqualTo("サクラドラッグ駅前店");
        assertThat(ReceiptFieldMatcher.scoreMerchantLine("サクラドラッグ駅前店", 3, 25))
                .isGreaterThan(ReceiptFieldMatcher.scoreMerchantLine("ハサクラドラッグ", 2, 55));
    }

    @Test
    void rejectsNoisyMerchantAndTransactionDateEvidence() {
        EvidenceResult noisyDate =
                new EvidenceResult(
                        "k",
                        "transactionDate",
                        1,
                        500,
                        100,
                        530,
                        700,
                        "レシートNo:0029-02-8031-00009922",
                        BigDecimal.valueOf(0.95));
        EvidenceResult noisyMerchant =
                new EvidenceResult(
                        "k",
                        "merchantName",
                        1,
                        320,
                        100,
                        350,
                        700,
                        "登銀番号:T1-0000-0000-0000",
                        BigDecimal.valueOf(0.95));
        EvidenceResult validMerchant =
                new EvidenceResult(
                        "k",
                        "merchantName",
                        1,
                        275,
                        100,
                        300,
                        700,
                        "サクラドラッグ駅前店",
                        BigDecimal.valueOf(0.96));
        EvidenceResult validDate =
                new EvidenceResult(
                        "k",
                        "transactionDate",
                        1,
                        460,
                        100,
                        490,
                        700,
                        "2026年 11月 25日 (水) 11:36TM",
                        BigDecimal.valueOf(0.95));
        assertThat(ReceiptFieldMatcher.isUsableEvidence(noisyDate)).isFalse();
        assertThat(ReceiptFieldMatcher.isUsableEvidence(noisyMerchant)).isFalse();
        assertThat(ReceiptFieldMatcher.isUsableEvidence(validMerchant)).isTrue();
        assertThat(ReceiptFieldMatcher.isUsableEvidence(validDate)).isTrue();
    }
}
