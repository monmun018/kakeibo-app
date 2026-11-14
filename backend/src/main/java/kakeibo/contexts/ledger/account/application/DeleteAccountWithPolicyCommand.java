package kakeibo.contexts.ledger.account.application;

import java.util.UUID;

/** Command to safely delete an account enforcing policy, revision, and confirmation name. */
public record DeleteAccountWithPolicyCommand(
        UUID userId,
        UUID accountId,
        String idempotencyKey,
        String transferPolicy,
        String previewRevision,
        String confirmationAccountName,
        UUID backupJobId,
        Boolean backupAcknowledged,
        Boolean backupSkipped,
        UUID operationId) {
    /** Accepts legacy callers that do not yet supply a recovery operation ID. */
    public DeleteAccountWithPolicyCommand(
            UUID userId,
            UUID accountId,
            String idempotencyKey,
            String transferPolicy,
            String previewRevision,
            String confirmationAccountName,
            UUID backupJobId,
            Boolean backupAcknowledged,
            Boolean backupSkipped) {
        this(
                userId,
                accountId,
                idempotencyKey,
                transferPolicy,
                previewRevision,
                confirmationAccountName,
                backupJobId,
                backupAcknowledged,
                backupSkipped,
                null);
    }
}
