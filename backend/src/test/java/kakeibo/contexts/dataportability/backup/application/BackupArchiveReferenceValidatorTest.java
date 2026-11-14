package kakeibo.contexts.dataportability.backup.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BackupArchiveReferenceValidatorTest {

    private final BackupArchiveReferenceValidator validator =
            new BackupArchiveReferenceValidator();

    @Test
    @DisplayName(
            "Should accept valid archive with active/archived accounts, transfers, provenance, and deleted originAccountId")
    void shouldAcceptValidArchiveIncludingArchivedAndDeletedOrigin() {
        UUID userId = UUID.randomUUID();
        UUID activeAccountId = UUID.randomUUID();
        UUID archivedAccountId = UUID.randomUUID();
        UUID deletedOriginAccountId = UUID.randomUUID();

        AccountSnapshot activeAccount = account(activeAccountId, "Main Bank", null);
        AccountSnapshot archivedAccount =
                account(archivedAccountId, "Old Bank", OffsetDateTime.parse("2026-08-01T00:00:00Z"));

        TransactionSnapshot expenseWithDeletedOrigin =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.valueOf(1200),
                        "JPY",
                        LocalDate.of(2026, 8, 2),
                        archivedAccountId,
                        null,
                        null,
                        "Groceries",
                        "Archived wallet with origin",
                        "posted",
                        null,
                        null,
                        null,
                        new TransactionSource(
                                "bank_csv",
                                "mufg",
                                activeAccountId.toString(),
                                "doc-1",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                (short) 1,
                                "doc-1",
                                (short) 1),
                        "account_deletion_transfer",
                        deletedOriginAccountId,
                        "Deleted Wallet",
                        "OUTGOING",
                        UUID.randomUUID(),
                        OffsetDateTime.parse("2026-08-01T12:00:00Z"));

        TransactionSnapshot transfer =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "transfer",
                        BigDecimal.valueOf(5000),
                        "JPY",
                        LocalDate.of(2026, 8, 3),
                        activeAccountId,
                        archivedAccountId,
                        null,
                        null,
                        "Move funds",
                        "posted",
                        null,
                        null);

        ParsedBackupArchive archive =
                archive(userId, List.of(activeAccount, archivedAccount), List.of(expenseWithDeletedOrigin, transfer));

        assertThatCode(() -> validator.validate(archive)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Should reject transaction referencing missing accountId in archive")
    void shouldRejectMissingAccountReference() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID missingAccountId = UUID.randomUUID();
        UUID txnId = UUID.randomUUID();

        TransactionSnapshot missingRefTxn =
                transaction(txnId, "expense", missingAccountId, null, null);
        ParsedBackupArchive archive =
                archive(userId, List.of(account(accountId, "Wallet", null)), List.of(missingRefTxn));

        assertThatThrownBy(() -> validator.validate(archive))
                .isInstanceOf(RestoreInvalidArchiveException.class)
                .satisfies(
                        ex -> {
                            RestoreInvalidArchiveException err = (RestoreInvalidArchiveException) ex;
                            assertThat(err.errorCode())
                                    .isEqualTo(RestoreInvalidArchiveException.CODE_INVALID_ACCOUNT_REFERENCE);
                            assertThat(err.errorCount()).isEqualTo(1);
                            assertThat(err.samples()).hasSize(1);
                            assertThat(err.samples().getFirst().transactionId()).isEqualTo(txnId);
                            assertThat(err.samples().getFirst().location()).isEqualTo("transactions[0]");
                            assertThat(err.samples().getFirst().field()).isEqualTo("accountId");
                            assertThat(err.samples().getFirst().reason()).isEqualTo("ACCOUNT_NOT_IN_ARCHIVE");
                        });
    }

    @Test
    @DisplayName("Should reject duplicate account IDs and null account IDs in accounts.json")
    void shouldRejectDuplicateAndNullAccountIds() {
        UUID userId = UUID.randomUUID();
        UUID dupId = UUID.randomUUID();

        ParsedBackupArchive archive =
                archive(
                        userId,
                        List.of(account(dupId, "A", null), account(dupId, "B", null), account(null, "C", null)),
                        List.of());

        assertThatThrownBy(() -> validator.validate(archive))
                .isInstanceOf(RestoreInvalidArchiveException.class)
                .satisfies(
                        ex -> {
                            RestoreInvalidArchiveException err = (RestoreInvalidArchiveException) ex;
                            assertThat(err.errorCount()).isEqualTo(2);
                            assertThat(err.samples())
                                    .extracting(RestoreInvalidArchiveException.InvalidReferenceSample::reason)
                                    .containsExactly("DUPLICATE_ACCOUNT_ID", "MISSING_ACCOUNT_ID");
                        });
    }

    @Test
    @DisplayName("Should reject invalid transfer endpoints and non-transfer with toAccountId")
    void shouldRejectTransferEndpointViolations() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID missingToId = UUID.randomUUID();

        TransactionSnapshot missingTo =
                transaction(UUID.randomUUID(), "transfer", accountId, null, null);
        TransactionSnapshot orphanTo =
                transaction(UUID.randomUUID(), "transfer", accountId, missingToId, null);
        TransactionSnapshot selfTransfer =
                transaction(UUID.randomUUID(), "transfer", accountId, accountId, null);
        TransactionSnapshot nonTransferWithTo =
                transaction(UUID.randomUUID(), "expense", accountId, accountId, null);

        ParsedBackupArchive archive =
                archive(
                        userId,
                        List.of(account(accountId, "Cash", null)),
                        List.of(missingTo, orphanTo, selfTransfer, nonTransferWithTo));

        assertThatThrownBy(() -> validator.validate(archive))
                .isInstanceOf(RestoreInvalidArchiveException.class)
                .satisfies(
                        ex -> {
                            RestoreInvalidArchiveException err = (RestoreInvalidArchiveException) ex;
                            assertThat(err.errorCount()).isEqualTo(4);
                            assertThat(err.samples())
                                    .extracting(RestoreInvalidArchiveException.InvalidReferenceSample::reason)
                                    .containsExactly(
                                            "MISSING_TRANSFER_TO_ACCOUNT",
                                            "TO_ACCOUNT_NOT_IN_ARCHIVE",
                                            "SAME_ACCOUNT_TRANSFER",
                                            "NON_TRANSFER_HAS_TO_ACCOUNT");
                        });
    }

    @Test
    @DisplayName("Should reject invalid or missing source.providerAccountRef provenance")
    void shouldRejectInvalidProvenanceAccountReference() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID missingProviderAccountId = UUID.randomUUID();

        TransactionSnapshot nonUuidSource =
                transaction(
                        UUID.randomUUID(),
                        "expense",
                        accountId,
                        null,
                        new TransactionSource(
                                "bank_csv",
                                "mufg",
                                "not-a-uuid",
                                "doc-1",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                (short) 1,
                                "doc-1",
                                (short) 1));
        TransactionSnapshot orphanUuidSource =
                transaction(
                        UUID.randomUUID(),
                        "expense",
                        accountId,
                        null,
                        new TransactionSource(
                                "bank_csv",
                                "mufg",
                                missingProviderAccountId.toString(),
                                "doc-2",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                (short) 1,
                                "doc-2",
                                (short) 1));

        ParsedBackupArchive archive =
                archive(
                        userId,
                        List.of(account(accountId, "Cash", null)),
                        List.of(nonUuidSource, orphanUuidSource));

        assertThatThrownBy(() -> validator.validate(archive))
                .isInstanceOf(RestoreInvalidArchiveException.class)
                .satisfies(
                        ex -> {
                            RestoreInvalidArchiveException err = (RestoreInvalidArchiveException) ex;
                            assertThat(err.errorCount()).isEqualTo(2);
                            assertThat(err.samples())
                                    .extracting(RestoreInvalidArchiveException.InvalidReferenceSample::reason)
                                    .containsExactly(
                                            "INVALID_PROVIDER_ACCOUNT_REF", "PROVIDER_ACCOUNT_NOT_IN_ARCHIVE");
                        });
    }

    @Test
    @DisplayName("Should cap error samples at 20 while reporting full errorCount")
    void shouldCapSamplesWhileReportingTotalErrorCount() {
        UUID userId = UUID.randomUUID();
        UUID validAccountId = UUID.randomUUID();
        UUID missingAccountId = UUID.randomUUID();
        List<TransactionSnapshot> txns = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            txns.add(transaction(UUID.randomUUID(), "expense", missingAccountId, null, null));
        }

        ParsedBackupArchive archive =
                archive(userId, List.of(account(validAccountId, "Cash", null)), txns);

        assertThatThrownBy(() -> validator.validate(archive))
                .isInstanceOf(RestoreInvalidArchiveException.class)
                .satisfies(
                        ex -> {
                            RestoreInvalidArchiveException err = (RestoreInvalidArchiveException) ex;
                            assertThat(err.errorCount()).isEqualTo(25);
                            assertThat(err.samples()).hasSize(20);
                        });
    }

    private AccountSnapshot account(UUID id, String name, OffsetDateTime archivedAt) {
        return new AccountSnapshot(
                id,
                name,
                "cash",
                "JPY",
                null,
                null,
                BigDecimal.ZERO,
                null,
                BigDecimal.ZERO,
                null,
                null,
                null,
                archivedAt);
    }

    private TransactionSnapshot transaction(
            UUID id, String type, UUID accountId, UUID toAccountId, TransactionSource source) {
        return new TransactionSnapshot(
                id,
                type,
                BigDecimal.valueOf(100),
                "JPY",
                LocalDate.of(2026, 8, 1),
                accountId,
                toAccountId,
                null,
                "Test",
                null,
                "posted",
                null,
                null,
                null,
                source);
    }

    private ParsedBackupArchive archive(
            UUID userId, List<AccountSnapshot> accounts, List<TransactionSnapshot> transactions) {
        return new ParsedBackupArchive(
                new BackupManifest(
                        "2.0",
                        "2026.09",
                        OffsetDateTime.now(),
                        userId,
                        accounts.size(),
                        0,
                        transactions.size(),
                        0,
                        "sha"),
                accounts,
                List.of(),
                transactions,
                List.of());
    }
}
