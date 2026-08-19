package kakeibo.contexts.dataportability.backup.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class JsonBackupReaderTest {

  private ObjectMapper objectMapper;
  private JsonBackupReader reader;

  @BeforeEach
  void setUp() {
    objectMapper = new ObjectMapper();
    reader = new JsonBackupReader(objectMapper);
  }

  @Test
  @DisplayName("Should successfully parse a valid backup archive")
  void shouldParseValidBackupArchive() throws Exception {
    UUID userId = UUID.randomUUID();
    UUID accountId = UUID.randomUUID();

    AccountSnapshot account =
        new AccountSnapshot(
            accountId,
            "Wallet",
            "cash",
            "JPY",
            null,
            null,
            BigDecimal.ZERO,
            null,
            BigDecimal.valueOf(5000),
            null,
            null);

    BackupManifest manifest =
        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 0, 0, "dummy_sha");

    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try (ZipOutputStream zos = new ZipOutputStream(baos)) {
      zos.putNextEntry(new ZipEntry("manifest.json"));
      zos.write(objectMapper.writeValueAsBytes(manifest));
      zos.closeEntry();

      zos.putNextEntry(new ZipEntry("accounts.json"));
      zos.write(objectMapper.writeValueAsBytes(List.of(account)));
      zos.closeEntry();

      zos.putNextEntry(new ZipEntry("categories.json"));
      zos.write(objectMapper.writeValueAsBytes(List.of()));
      zos.closeEntry();

      zos.putNextEntry(new ZipEntry("transactions.json"));
      zos.write(objectMapper.writeValueAsBytes(List.of()));
      zos.closeEntry();

      zos.putNextEntry(new ZipEntry("budgets.json"));
      zos.write(objectMapper.writeValueAsBytes(List.of()));
      zos.closeEntry();
    }

    ParsedBackupArchive archive = reader.read(new ByteArrayInputStream(baos.toByteArray()));

    assertThat(archive.manifest().userId()).isEqualTo(userId);
    assertThat(archive.accounts()).hasSize(1);
    assertThat(archive.accounts().get(0).name()).isEqualTo("Wallet");
    assertThat(archive.categories()).isEmpty();
    assertThat(archive.transactions()).isEmpty();
    assertThat(archive.budgets()).isEmpty();
  }

  @Test
  @DisplayName("Should reject archives with zip-slip path traversal")
  void shouldRejectZipSlip() throws Exception {
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try (ZipOutputStream zos = new ZipOutputStream(baos)) {
      zos.putNextEntry(new ZipEntry("../evil.json"));
      zos.write("{}".getBytes());
      zos.closeEntry();
    }

    assertThatThrownBy(() -> reader.read(new ByteArrayInputStream(baos.toByteArray())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Malicious zip entry path detected");
  }

  @Test
  @DisplayName("Should reject archives exceeding maximum allowed entry count")
  void shouldRejectExcessiveEntries() throws Exception {
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try (ZipOutputStream zos = new ZipOutputStream(baos)) {
      for (int i = 0; i < 25; i++) {
        zos.putNextEntry(new ZipEntry("file_" + i + ".json"));
        zos.write("{}".getBytes());
        zos.closeEntry();
      }
    }

    assertThatThrownBy(() -> reader.read(new ByteArrayInputStream(baos.toByteArray())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maximum allowed entry count");
  }

  @Test
  @DisplayName("Should reject archives missing manifest.json")
  void shouldRejectMissingManifest() throws Exception {
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try (ZipOutputStream zos = new ZipOutputStream(baos)) {
      zos.putNextEntry(new ZipEntry("accounts.json"));
      zos.write("[]".getBytes());
      zos.closeEntry();
    }

    assertThatThrownBy(() -> reader.read(new ByteArrayInputStream(baos.toByteArray())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("missing manifest.json");
  }

  @Test
  @DisplayName("Should reject archives where entity count differs from manifest")
  void shouldRejectCountMismatch() throws Exception {
    BackupManifest manifest =
        new BackupManifest(
            "1.0",
            "2026.08",
            OffsetDateTime.now(),
            UUID.randomUUID(),
            10, // Declares 10 accounts
            0,
            0,
            0,
            "dummy_sha");

    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try (ZipOutputStream zos = new ZipOutputStream(baos)) {
      zos.putNextEntry(new ZipEntry("manifest.json"));
      zos.write(objectMapper.writeValueAsBytes(manifest));
      zos.closeEntry();

      zos.putNextEntry(new ZipEntry("accounts.json"));
      zos.write("[]".getBytes()); // Only 0 accounts
      zos.closeEntry();
    }

    assertThatThrownBy(() -> reader.read(new ByteArrayInputStream(baos.toByteArray())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Account count mismatch");
  }
}
