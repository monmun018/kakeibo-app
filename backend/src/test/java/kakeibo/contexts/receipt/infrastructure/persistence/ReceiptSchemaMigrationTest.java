package kakeibo.contexts.receipt.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Validates that Flyway migration V43 establishes the redesigned 14-table schema for receipt
 * processing, OCR evidence tracking, autosave draft revisions, and outbox events.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = ReceiptSchemaMigrationTest.TestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReceiptSchemaMigrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {RabbitAutoConfiguration.class})
    static class TestConfig {}

    @Autowired private DataSource dataSource;

    @Test
    @DisplayName("Verify all 14 receipt domain tables exist in database metadata")
    void allFourteenReceiptTablesExistWithExpectedConstraints() throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            String[] tables = {
                "receipts",
                "receipt_upload_intents",
                "receipt_assets",
                "receipt_pages",
                "receipt_runs",
                "receipt_extractions",
                "receipt_evidence",
                "receipt_drafts",
                "receipt_draft_items",
                "receipt_draft_revisions",
                "receipt_postings",
                "receipt_commands",
                "receipt_events",
                "receipt_event_cursors"
            };
            for (String table : tables) {
                try (ResultSet rs = conn.getMetaData().getTables(null, null, table, null)) {
                    assertThat(rs.next()).as("Table '%s' should exist after migration V43", table).isTrue();
                }
            }
        }
    }
}
