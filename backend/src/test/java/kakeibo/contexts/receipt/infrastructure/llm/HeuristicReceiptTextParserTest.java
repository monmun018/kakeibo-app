package kakeibo.contexts.receipt.infrastructure.llm;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** Tests deterministic parsing rules in {@link HeuristicReceiptTextParser}. */
class HeuristicReceiptTextParserTest {

    private HeuristicReceiptTextParser parser;

    @BeforeEach
    void setUp() {
        parser = new HeuristicReceiptTextParser(new ObjectMapper());
    }

    @Test
    void ignoresPointsWhenExtractingTotal() {
        String rawText =
                """
                welcia 南多摩駅前店
                2026年09月11日（金）22:35
                リプトンレモンティー ￥138
                小計 8点 ￥1,244
                8%税客 ￥99
                合言十 ￥1,343
                電子マ-：iD ￥1,343
                今回术外合計 6P
                累計十林イト - 427P
                iD支払 ￥1,343
                """;

        ParsedReceiptResult result = parser.parse(rawText, new BigDecimal("0.90"));

        assertThat(result.merchantName()).isEqualTo("welcia 南多摩駅前店");
        assertThat(result.purchasedAt()).isEqualTo(LocalDate.of(2026, 9, 11));
        assertThat(result.total()).isEqualTo(new BigDecimal("1343.00"));
        assertThat(result.total()).isNotEqualTo(new BigDecimal("6.00"));
    }

    @Test
    void extractsJapaneseIsoDates() {
        String rawText =
                """
                Store Name
                2025年11月29日 12:26
                合計 ￥2,650
                """;

        ParsedReceiptResult result = parser.parse(rawText, new BigDecimal("0.95"));

        assertThat(result.purchasedAt()).isEqualTo(LocalDate.of(2025, 11, 29));
        assertThat(result.total()).isEqualTo(new BigDecimal("2650.00"));
    }

    @Test
    void detectsFullTotalWithoutSplittingDigits() {
        String rawText =
                """
                Store Name
                2026年09月11日（金）22:35
                合計 1343
                """;

        ParsedReceiptResult result = parser.parse(rawText, new BigDecimal("0.90"));

        assertThat(result.purchasedAt()).isEqualTo(LocalDate.of(2026, 9, 11));
        assertThat(result.total()).isEqualTo(new BigDecimal("1343.00"));
    }

    @Test
    void ignoresPointsWithSpaceAndPicksPaymentTotal() {
        String rawText =
                """
                Store Name
                2026-09-11
                合計 6 P
                iD支払 ￥1,343
                """;

        ParsedReceiptResult result = parser.parse(rawText, new BigDecimal("0.90"));

        assertThat(result.total()).isEqualTo(new BigDecimal("1343.00"));
    }

    @Test
    void ignoresAttachedPointsPicksPaymentTotal() {
        String rawText =
                """
                Store Name
                2026-09-11
                合計 1000P
                iD支払 ￥1,343
                """;

        ParsedReceiptResult result = parser.parse(rawText, new BigDecimal("0.90"));

        assertThat(result.total()).isEqualTo(new BigDecimal("1343.00"));
    }

    @Test
    void doesNotPickPointBalanceAsTotal() {
        String rawText =
                """
                Store Name
                2026-09-11
                ポイント残高 999 P
                商品 ￥138
                """;

        ParsedReceiptResult result = parser.parse(rawText, new BigDecimal("0.90"));

        assertThat(result.total()).isNull();
        assertThat(result.warnings()).anyMatch(w -> "TOTAL_NOT_FOUND".equals(w.code()));
    }

    @Test
    void ignoresTenderAndChangeLines() {
        String rawText =
                """
                Store Name
                2026-09-11
                お買上計 ￥1,343
                お預り ￥2,000
                お釣 ￥657
                """;

        ParsedReceiptResult result = parser.parse(rawText, new BigDecimal("0.90"));

        assertThat(result.total()).isEqualTo(new BigDecimal("1343.00"));
    }

    @Test
    void handlesFullWidthAndWhitespaceVariants() {
        String rawText =
                """
                Store Name
                2026-09-11
                合　計　￥ 1,343
                """;

        ParsedReceiptResult result = parser.parse(rawText, new BigDecimal("0.90"));

        assertThat(result.total()).isEqualTo(new BigDecimal("1343.00"));
    }
}
