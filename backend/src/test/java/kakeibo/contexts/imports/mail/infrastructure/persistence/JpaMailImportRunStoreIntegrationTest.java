package kakeibo.contexts.imports.mail.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Exercises the durable database contracts that make Mail Import resumable and safe to retry. */
@Testcontainers
class JpaMailImportRunStoreIntegrationTest {
  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:16-alpine")
          .withDatabaseName("kakeibo_mail_import")
          .withUsername("kakeibo")
          .withPassword("kakeibo");

  @Test
  void migratesExactlyTheSixMailImportTablesWithOperationalIndexes() throws Exception {
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .load()
        .migrate();

    try (Connection connection = POSTGRES.createConnection("")) {
      assertThat(mailImportTables(connection))
          .containsExactlyInAnyOrder(
              "mail_import_connections",
              "mail_import_verification_sessions",
              "mail_import_runs",
              "mail_import_messages",
              "mail_import_run_items",
              "mail_import_candidates");
      assertThat(indexExists(connection, "uq_mail_import_connection_current_user")).isTrue();
      assertThat(indexExists(connection, "uq_mail_import_active_run")).isTrue();
      assertThat(indexExists(connection, "ix_mail_import_candidate_cursor")).isTrue();
      assertThat(foreignKeyDeleteRule(connection, "mail_import_runs", "user_id"))
          .isEqualTo((short) DatabaseMetaData.importedKeyCascade);
      assertThat(foreignKeyDeleteRule(connection, "mail_import_candidates", "user_id"))
          .isEqualTo((short) DatabaseMetaData.importedKeyCascade);
      assertThat(foreignKeyDeleteRule(connection, "mail_import_candidates", "source_message_id"))
          .isEqualTo((short) DatabaseMetaData.importedKeySetNull);
      assertThat(foreignKeyDeleteRule(connection, "mail_import_candidates", "account_id"))
          .isEqualTo((short) DatabaseMetaData.importedKeySetNull);
      assertThat(foreignKeyDeleteRule(connection, "mail_import_candidates", "category_id"))
          .isEqualTo((short) DatabaseMetaData.importedKeySetNull);
      assertThat(columnIsRequired(connection, "mail_import_candidates", "occurred_at")).isTrue();
      assertThat(columnIsRequired(connection, "mail_import_candidates", "funding_breakdown_json"))
          .isTrue();
      assertThat(
              columnIsRequired(connection, "mail_import_messages", "authentication_evidence_json"))
          .isTrue();
      assertThat(columnIsRequired(connection, "mail_import_messages", "failure_code")).isFalse();
    }
  }

  private static List<String> mailImportTables(Connection connection) throws Exception {
    try (ResultSet result =
        connection
            .getMetaData()
            .getTables(null, "public", "mail_import_%", new String[] {"TABLE"})) {
      java.util.ArrayList<String> names = new java.util.ArrayList<>();
      while (result.next()) names.add(result.getString("TABLE_NAME"));
      return names;
    }
  }

  private static boolean indexExists(Connection connection, String indexName) throws Exception {
    try (var statement = connection.createStatement();
        ResultSet result =
            statement.executeQuery(
                "SELECT EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = '" + indexName + "')")) {
      result.next();
      return result.getBoolean(1);
    }
  }

  private static short foreignKeyDeleteRule(Connection connection, String table, String column)
      throws Exception {
    try (ResultSet result = connection.getMetaData().getImportedKeys(null, "public", table)) {
      while (result.next()) {
        if (column.equals(result.getString("FKCOLUMN_NAME"))) return result.getShort("DELETE_RULE");
      }
    }
    throw new AssertionError("Missing foreign key for " + table + "." + column);
  }

  private static boolean columnIsRequired(Connection connection, String table, String column)
      throws Exception {
    try (ResultSet result = connection.getMetaData().getColumns(null, "public", table, column)) {
      assertThat(result.next()).isTrue();
      return result.getInt("NULLABLE") == DatabaseMetaData.columnNoNulls;
    }
  }
}
