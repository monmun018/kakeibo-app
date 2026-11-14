package kakeibo.contexts.identity.auth.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class RefreshTokenSchemaContractTest {

    private static final int EXPECTED_NATIVE_UUID_V7_DEFAULT_COUNT = 41;

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_rotation")
                    .withUsername("kakeibo")
                    .withPassword("kakeibo");

    @Test
    void migratesLegacyTokensIntoHashOnlyIndependentFamilies() throws Exception {
        migrateThroughVersion28();

        UUID userId = UUID.randomUUID();
        UUID activeId = UUID.randomUUID();
        UUID revokedId = UUID.randomUUID();
        UUID expiredId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        insertLegacyFixtures(userId, activeId, revokedId, expiredId, now);

        migrateAll();

        try (Connection connection = POSTGRES.createConnection("")) {
            assertThat(tableExists(connection, "refresh_token_families")).isTrue();
            assertThat(tableExists(connection, "refresh_rotation_requests")).isTrue();
            assertThat(tableExists(connection, "auth_security_events")).isTrue();
            assertThat(columnExists(connection, "refresh_tokens", "token")).isFalse();
            assertThat(columnExists(connection, "refresh_tokens", "token_hash")).isTrue();

            try (Statement statement = connection.createStatement();
                    ResultSet rows =
                            statement.executeQuery(
                                    """
                                                        SELECT t.id, t.token_hash, t.generation, t.expires_at,
                                                                      f.id AS family_id, f.idle_expires_at, f.absolute_expires_at,
                                                                      f.revoked_at
                                                        FROM refresh_tokens t
                                                        JOIN refresh_token_families f ON f.id = t.family_id
                                                        ORDER BY CASE t.id
                                                                WHEN '%s' THEN 1
                                                                WHEN '%s' THEN 2
                                                                ELSE 3
                                                        END
                                                        """
                                            .formatted(activeId, revokedId))) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getObject("id", UUID.class)).isEqualTo(activeId);
                assertThat(rows.getString("token_hash")).isEqualTo(refreshHash("active-raw-token"));
                assertThat(rows.getInt("generation")).isZero();
                assertThat(rows.getObject("idle_expires_at", OffsetDateTime.class))
                        .isBeforeOrEqualTo(rows.getObject("absolute_expires_at", OffsetDateTime.class));
                UUID firstFamily = rows.getObject("family_id", UUID.class);
                assertThat(rows.getObject("revoked_at", OffsetDateTime.class)).isNull();

                assertThat(rows.next()).isTrue();
                UUID secondFamily = rows.getObject("family_id", UUID.class);
                assertThat(secondFamily).isNotEqualTo(firstFamily);
                assertThat(rows.getObject("revoked_at", OffsetDateTime.class)).isNotNull();

                assertThat(rows.next()).isTrue();
                assertThat(rows.getObject("family_id", UUID.class)).isNotIn(firstFamily, secondFamily);
                assertThat(rows.getObject("absolute_expires_at", OffsetDateTime.class))
                        .isEqualTo(rows.getObject("expires_at", OffsetDateTime.class));
                assertThat(rows.next()).isFalse();
            }

            assertThat(uniqueConstraintExists(connection, "refresh_tokens", "family_id, generation"))
                    .isTrue();
            assertThat(uniqueConstraintExists(connection, "refresh_tokens", "parent_token_id")).isTrue();
            assertThat(
                            uniqueConstraintExists(connection, "refresh_rotation_requests", "consumed_token_id"))
                    .isTrue();
            assertThat(legacyUuidDefaultCount(connection)).isZero();
            assertThat(nativeUuidV7DefaultCount(connection))
                    .isGreaterThanOrEqualTo(EXPECTED_NATIVE_UUID_V7_DEFAULT_COUNT);
        }
    }

    private static void migrateThroughVersion28() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .target("28")
                .load()
                .migrate();
    }

    private static void migrateAll() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .load()
                .migrate();
    }

    private static void insertLegacyFixtures(
            UUID userId, UUID activeId, UUID revokedId, UUID expiredId, OffsetDateTime now)
            throws Exception {
        try (Connection connection = POSTGRES.createConnection("");
                Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    """
                                        INSERT INTO users (id, email, password_hash)
                                        VALUES ('%s', 'rotation@example.com', 'hash')
                                        """
                            .formatted(userId));
            statement.executeUpdate(
                    legacyInsert(
                            activeId,
                            userId,
                            "active-raw-token",
                            UUID.randomUUID(),
                            now.plusDays(5),
                            false,
                            now.minusDays(2)));
            statement.executeUpdate(
                    legacyInsert(
                            revokedId,
                            userId,
                            "revoked-raw-token",
                            UUID.randomUUID(),
                            now.plusDays(4),
                            true,
                            now.minusDays(1)));
            statement.executeUpdate(
                    legacyInsert(
                            expiredId,
                            userId,
                            "expired-raw-token",
                            UUID.randomUUID(),
                            now.minusMinutes(1),
                            false,
                            now.minusDays(8)));
        }
    }

    private static String legacyInsert(
            UUID id,
            UUID userId,
            String token,
            UUID jti,
            OffsetDateTime expiresAt,
            boolean revoked,
            OffsetDateTime createdAt) {
        return """
                                INSERT INTO refresh_tokens (id, user_id, token, jti, expires_at, revoked, created_at)
                                VALUES ('%s', '%s', '%s', '%s', '%s', %s, '%s')
                                """
                .formatted(id, userId, token, jti, expiresAt, revoked, createdAt);
    }

    private static boolean tableExists(Connection connection, String table) throws Exception {
        try (ResultSet result =
                connection.getMetaData().getTables(null, "public", table, new String[] {"TABLE"})) {
            return result.next();
        }
    }

    private static boolean columnExists(Connection connection, String table, String column)
            throws Exception {
        try (ResultSet result = connection.getMetaData().getColumns(null, "public", table, column)) {
            return result.next();
        }
    }

    private static boolean uniqueConstraintExists(Connection connection, String table, String columns)
            throws Exception {
        String query =
                """
                                SELECT EXISTS (
                                        SELECT 1
                                        FROM pg_constraint constraint_row
                                        JOIN pg_class table_row ON table_row.oid = constraint_row.conrelid
                                        WHERE table_row.relname = '%s'
                                            AND constraint_row.contype = 'u'
                                            AND pg_get_constraintdef(constraint_row.oid) LIKE 'UNIQUE (%%%s%%)'
                                )
                                """
                        .formatted(table, columns);
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(query)) {
            result.next();
            return result.getBoolean(1);
        }
    }

    private static int legacyUuidDefaultCount(Connection connection) throws Exception {
        String query =
                """
                SELECT COUNT(*)
                FROM information_schema.columns
                WHERE table_schema = 'public'
                    AND data_type = 'uuid'
                    AND (column_default LIKE '%uuid_generate_v4%' OR column_default LIKE '%gen_random_uuid%')
                """;
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(query)) {
            result.next();
            return result.getInt(1);
        }
    }

    private static int nativeUuidV7DefaultCount(Connection connection) throws Exception {
        String query =
                """
                SELECT COUNT(*)
                FROM information_schema.columns
                WHERE table_schema = 'public'
                    AND data_type = 'uuid'
                    AND column_default = 'uuidv7()'
                """;
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(query)) {
            result.next();
            return result.getInt(1);
        }
    }

    private static String refreshHash(String rawToken) throws Exception {
        byte[] digest =
                MessageDigest.getInstance("SHA-256")
                        .digest(("refresh-token:v1:" + rawToken).getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}
