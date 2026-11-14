package kakeibo.contexts.dataportability.backup.application;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.RestoreInvalidArchiveException.InvalidReferenceSample;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import org.springframework.stereotype.Component;

/**
 * Validates intra-archive account references and provenance links before a restore session is
 * accepted on upload/preview or executed during commit.
 */
@Component
public class BackupArchiveReferenceValidator {

    private static final int MAX_SAMPLES = 20;
    private static final String TYPE_TRANSFER = "transfer";

    /**
     * Verifies that {@code accounts.json} contains unique non-null IDs and every transaction in the
     * archive references valid archive accounts (including both endpoints of transfers and Mongo
     * source provenance accounts).
     *
     * @throws RestoreInvalidArchiveException when any account reference in the archive is invalid
     */
    public void validate(ParsedBackupArchive archive) {
        if (archive == null) {
            return;
        }

        List<InvalidReferenceSample> samples = new ArrayList<>();
        int totalErrors = 0;

        // Step 1: Build account ID index from accounts.json and reject missing or duplicate IDs
        Set<UUID> archiveAccountIds = new HashSet<>();
        List<AccountSnapshot> accounts = archive.accounts() != null ? archive.accounts() : List.of();
        for (int i = 0; i < accounts.size(); i++) {
            AccountSnapshot account = accounts.get(i);
            String location = "accounts[" + i + "]";
            if (account.id() == null) {
                totalErrors++;
                addSample(samples, new InvalidReferenceSample(null, location, "id", "MISSING_ACCOUNT_ID"));
                continue;
            }
            if (!archiveAccountIds.add(account.id())) {
                totalErrors++;
                addSample(
                        samples, new InvalidReferenceSample(null, location, "id", "DUPLICATE_ACCOUNT_ID"));
            }
        }

        // Step 2: Validate every transaction's primary account, transfer target account, and provenance
        List<TransactionSnapshot> transactions =
                archive.transactions() != null ? archive.transactions() : List.of();
        for (int i = 0; i < transactions.size(); i++) {
            TransactionSnapshot txn = transactions.get(i);
            String location = "transactions[" + i + "]";
            UUID txnId = txn.id();

            if (txn.accountId() == null) {
                totalErrors++;
                addSample(
                        samples,
                        new InvalidReferenceSample(txnId, location, "accountId", "MISSING_ACCOUNT_ID"));
            } else if (!archiveAccountIds.contains(txn.accountId())) {
                totalErrors++;
                addSample(
                        samples,
                        new InvalidReferenceSample(
                                txnId, location, "accountId", "ACCOUNT_NOT_IN_ARCHIVE"));
            }

            if (TYPE_TRANSFER.equalsIgnoreCase(txn.type())) {
                if (txn.toAccountId() == null) {
                    totalErrors++;
                    addSample(
                            samples,
                            new InvalidReferenceSample(
                                    txnId, location, "toAccountId", "MISSING_TRANSFER_TO_ACCOUNT"));
                } else {
                    if (!archiveAccountIds.contains(txn.toAccountId())) {
                        totalErrors++;
                        addSample(
                                samples,
                                new InvalidReferenceSample(
                                        txnId, location, "toAccountId", "TO_ACCOUNT_NOT_IN_ARCHIVE"));
                    }
                    if (txn.accountId() != null && txn.accountId().equals(txn.toAccountId())) {
                        totalErrors++;
                        addSample(
                                samples,
                                new InvalidReferenceSample(
                                        txnId, location, "toAccountId", "SAME_ACCOUNT_TRANSFER"));
                    }
                }
            } else if (txn.toAccountId() != null) {
                totalErrors++;
                addSample(
                        samples,
                        new InvalidReferenceSample(
                                txnId, location, "toAccountId", "NON_TRANSFER_HAS_TO_ACCOUNT"));
            }

            TransactionSource source = txn.source();
            if (source != null
                    && source.providerCode() != null
                    && source.sourceDocumentRef() != null
                    && source.providerAccountRef() != null) {
                UUID providerAccountId = parseUuidOrNull(source.providerAccountRef());
                if (providerAccountId == null) {
                    totalErrors++;
                    addSample(
                            samples,
                            new InvalidReferenceSample(
                                    txnId,
                                    location,
                                    "source.providerAccountRef",
                                    "INVALID_PROVIDER_ACCOUNT_REF"));
                } else if (!archiveAccountIds.contains(providerAccountId)) {
                    totalErrors++;
                    addSample(
                            samples,
                            new InvalidReferenceSample(
                                    txnId,
                                    location,
                                    "source.providerAccountRef",
                                    "PROVIDER_ACCOUNT_NOT_IN_ARCHIVE"));
                }
            }
        }

        if (totalErrors > 0) {
            throw new RestoreInvalidArchiveException(
                    RestoreInvalidArchiveException.CODE_INVALID_ACCOUNT_REFERENCE,
                    String.format(
                            "Backup archive contains %d invalid account reference error(s)", totalErrors),
                    totalErrors,
                    samples);
        }
    }

    private void addSample(
            List<InvalidReferenceSample> samples, InvalidReferenceSample candidateSample) {
        if (samples.size() < MAX_SAMPLES) {
            samples.add(candidateSample);
        }
    }

    private UUID parseUuidOrNull(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
