package kakeibo.contexts.imports.statement.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportItemResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportMetadata;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportStats;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportWarningResult;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.NewSession;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class StatementImportMapperTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID SESSION_ID = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-7000-8000-000000000003");

    @Test
    void retainsPreviewJsonHashAndExactTwentyFourHourExpiry() {
        StatementImportMapper mapper = new StatementImportMapper(new ObjectMapper());
        ImportPreviewResult preview = preview();

        TransactionImportSessionEntity entity =
                mapper.newEntity(new NewSession(USER_ID, "SUICA", preview, new byte[] {1, 2, 3}));

        assertThat(entity.getUserId()).isEqualTo(USER_ID);
        assertThat(entity.getRawSha256())
                .isEqualTo("039058c6f2c0cb492c533b0a4d14ef77cc0f78abccced5287d84a1a2011cfb81");
        assertThat(entity.getExpiresAt()).isEqualTo(entity.getCreatedAt().plusHours(24));
        assertThat(entity.getMetadataJson()).contains("1234");
        assertThat(entity.getItemsJson()).contains("row-1", "Mercari");
        assertThat(entity.getWarningsJson()).contains("ROW_DATE_UNPARSEABLE");
        assertThat(entity.getStatsJson()).contains("parsedRows");

        entity.setId(SESSION_ID);
        entity.setAccountId(ACCOUNT_ID);
        var restored = mapper.toStoredSession(entity);

        assertThat(restored.id()).isEqualTo(SESSION_ID);
        assertThat(restored.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(restored.preview())
                .isEqualTo(
                        new ImportPreviewResult(
                                SESSION_ID,
                                preview.parserVersion(),
                                preview.metadata(),
                                preview.stats(),
                                preview.items(),
                                preview.warnings()));
    }

    static ImportPreviewResult preview() {
        return new ImportPreviewResult(
                null,
                "1.1.0",
                new ImportMetadata(
                        "1234", "JPY", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 12), "Suica"),
                new ImportStats(1, 3, 1, 1, 1),
                List.of(
                        new ImportItemResult(
                                "row-1",
                                LocalDate.of(2026, 8, 9),
                                "Mercari",
                                new BigDecimal("-1200.00"),
                                "JPY",
                                "EXPENSE",
                                new BigDecimal("10000.00"),
                                "raw")),
                List.of(
                        new ImportWarningResult("ROW_DATE_UNPARSEABLE", "Cannot parse date", 2, "bad row")));
    }
}
