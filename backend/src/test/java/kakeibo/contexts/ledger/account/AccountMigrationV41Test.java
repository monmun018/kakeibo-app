package kakeibo.contexts.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class AccountMigrationV41Test {

    @Test
    void migrationV41ContainsRequiredArchiveAndOriginSchemaChanges() throws IOException {
        String resourcePath = "/db/migration/V41__add_account_archive_and_safe_deletion.sql";
        try (InputStream in = getClass().getResourceAsStream(resourcePath)) {
            assertThat(in).withFailMessage("Migration V41 file must exist on classpath").isNotNull();
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertThat(sql).contains("archived_at TIMESTAMPTZ NULL");
            assertThat(sql).contains("origin_kind VARCHAR(32) NOT NULL DEFAULT 'regular'");
            assertThat(sql).contains("account_deletion_operations");
            assertThat(sql).contains("receipt_sessions_confirmed_transaction_id_fkey");
            assertThat(sql).contains("csv_import_sessions_target_account_id_fkey");
        }
    }
}
