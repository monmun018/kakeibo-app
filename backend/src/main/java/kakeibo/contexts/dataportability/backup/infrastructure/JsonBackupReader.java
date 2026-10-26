package kakeibo.contexts.dataportability.backup.infrastructure;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.BudgetSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.CategorySnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Validates and parses structured JSON backup ZIP archives with Zip Slip and ZIP bomb protection.
 */
@Component
public class JsonBackupReader {

  private static final Set<String> SUPPORTED_SCHEMA_VERSIONS = Set.of("1.0", "2.0", "3.0");
  private static final int MAX_ENTRIES = 20;
  private static final long MAX_ENTRY_SIZE_BYTES = 25 * 1024 * 1024L; // 25 MB per JSON file
  private static final long MAX_TOTAL_UNCOMPRESSED_BYTES =
      50 * 1024 * 1024L; // 50 MB total decompressed

  private final ObjectMapper objectMapper;

  /** Constructs the backup reader with JSON object mapper. */
  public JsonBackupReader(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  /**
   * Reads, validates, and parses the given ZIP stream into structured entity snapshot records.
   *
   * @param inputStream stream containing the backup ZIP bytes
   * @return the fully parsed backup archive
   * @throws IOException if reading the archive or JSON fails
   * @throws IllegalArgumentException if archive structure or manifest is invalid
   */
  public ParsedBackupArchive read(InputStream inputStream) throws IOException {
    Map<String, byte[]> entries = new HashMap<>();
    int entryCount = 0;
    long totalBytesRead = 0;

    try (ZipInputStream zis = new ZipInputStream(inputStream)) {
      ZipEntry entry;
      while ((entry = zis.getNextEntry()) != null) {
        entryCount++;
        if (entryCount > MAX_ENTRIES) {
          throw new IllegalArgumentException(
              "Backup archive exceeds maximum allowed entry count: " + MAX_ENTRIES);
        }

        String name = entry.getName();

        // Step 1: Zip Slip defense - reject malicious path traversals
        if (name.contains("..") || name.startsWith("/") || name.startsWith("\\")) {
          throw new IllegalArgumentException("Malicious zip entry path detected: " + name);
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int len;
        long entryBytes = 0;
        while ((len = zis.read(buffer)) > 0) {
          entryBytes += len;
          totalBytesRead += len;
          if (entryBytes > MAX_ENTRY_SIZE_BYTES) {
            throw new IllegalArgumentException(
                String.format(
                    "Zip entry %s exceeds maximum allowed size of %d bytes",
                    name, MAX_ENTRY_SIZE_BYTES));
          }
          if (totalBytesRead > MAX_TOTAL_UNCOMPRESSED_BYTES) {
            throw new IllegalArgumentException(
                String.format(
                    "Backup archive decompressed size exceeds limit of %d bytes",
                    MAX_TOTAL_UNCOMPRESSED_BYTES));
          }
          baos.write(buffer, 0, len);
        }
        entries.put(name, baos.toByteArray());
        zis.closeEntry();
      }
    }

    // Step 2: Validate mandatory manifest entry
    byte[] manifestBytes = entries.get("manifest.json");
    if (manifestBytes == null) {
      throw new IllegalArgumentException("Backup archive is missing manifest.json");
    }

    BackupManifest manifest = objectMapper.readValue(manifestBytes, BackupManifest.class);
    if (!SUPPORTED_SCHEMA_VERSIONS.contains(manifest.schemaVersion())) {
      throw new IllegalArgumentException(
          "Unsupported backup schema version: " + manifest.schemaVersion());
    }

    // Step 3: Parse entity snapshot entries with graceful fallbacks
    List<AccountSnapshot> accounts =
        entries.containsKey("accounts.json")
            ? objectMapper.readValue(
                entries.get("accounts.json"), new TypeReference<List<AccountSnapshot>>() {})
            : List.of();

    List<CategorySnapshot> categories =
        entries.containsKey("categories.json")
            ? objectMapper.readValue(
                entries.get("categories.json"), new TypeReference<List<CategorySnapshot>>() {})
            : List.of();

    List<TransactionSnapshot> transactions =
        entries.containsKey("transactions.json")
            ? objectMapper.readValue(
                entries.get("transactions.json"), new TypeReference<List<TransactionSnapshot>>() {})
            : List.of();

    List<BudgetSnapshot> budgets =
        entries.containsKey("budgets.json")
            ? objectMapper.readValue(
                entries.get("budgets.json"), new TypeReference<List<BudgetSnapshot>>() {})
            : List.of();

    // Step 4: Verify entity counts against manifest
    if (manifest.accountCount() != accounts.size()) {
      throw new IllegalArgumentException(
          String.format(
              "Account count mismatch: manifest declares %d but archive contains %d",
              manifest.accountCount(), accounts.size()));
    }
    if (manifest.categoryCount() != categories.size()) {
      throw new IllegalArgumentException(
          String.format(
              "Category count mismatch: manifest declares %d but archive contains %d",
              manifest.categoryCount(), categories.size()));
    }
    if (manifest.transactionCount() != transactions.size()) {
      throw new IllegalArgumentException(
          String.format(
              "Transaction count mismatch: manifest declares %d but archive contains %d",
              manifest.transactionCount(), transactions.size()));
    }
    if (manifest.budgetCount() != budgets.size()) {
      throw new IllegalArgumentException(
          String.format(
              "Budget count mismatch: manifest declares %d but archive contains %d",
              manifest.budgetCount(), budgets.size()));
    }

    var finance =
        entries.containsKey("finance.json")
            ? objectMapper.readValue(
                entries.get("finance.json"),
                kakeibo.contexts.ledger.finance.application.FinancialBackupPort.Archive.class)
            : kakeibo.contexts.ledger.finance.application.FinancialBackupPort.Archive.empty();
    if ("3.0".equals(manifest.schemaVersion())) {
      if (!entries.containsKey("finance.json"))
        throw new IllegalArgumentException("Finance backup payload missing");
      try {
        var md = java.security.MessageDigest.getInstance("SHA-256");
        for (String name :
            List.of(
                "accounts.json",
                "categories.json",
                "transactions.json",
                "budgets.json",
                "finance.json")) {
          if (!entries.containsKey(name))
            throw new IllegalArgumentException("Backup payload missing: " + name);
          md.update(entries.get(name));
        }
        if (!java.util.HexFormat.of().formatHex(md.digest()).equals(manifest.checksumSha256()))
          throw new IllegalArgumentException("Backup payload checksum mismatch");
      } catch (java.security.NoSuchAlgorithmException ex) {
        throw new IllegalStateException(ex);
      }
    }
    return new ParsedBackupArchive(manifest, accounts, categories, transactions, budgets, finance);
  }

  /** Carries parsed snapshot data and manifest metadata extracted from a backup ZIP. */
  public record ParsedBackupArchive(
      BackupManifest manifest,
      List<AccountSnapshot> accounts,
      List<CategorySnapshot> categories,
      List<TransactionSnapshot> transactions,
      List<BudgetSnapshot> budgets,
      kakeibo.contexts.ledger.finance.application.FinancialBackupPort.Archive finance) {
    public ParsedBackupArchive(
        BackupManifest manifest,
        List<AccountSnapshot> accounts,
        List<CategorySnapshot> categories,
        List<TransactionSnapshot> transactions,
        List<BudgetSnapshot> budgets) {
      this(
          manifest,
          accounts,
          categories,
          transactions,
          budgets,
          kakeibo.contexts.ledger.finance.application.FinancialBackupPort.Archive.empty());
    }
  }
}
