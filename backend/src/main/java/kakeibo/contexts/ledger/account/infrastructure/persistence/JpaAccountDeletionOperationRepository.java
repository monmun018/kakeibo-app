package kakeibo.contexts.ledger.account.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountDeletionOperationRepository;
import kakeibo.contexts.ledger.account.application.AccountDeletionOperationResult;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** JPA implementation of the account deletion operation persistence port. */
@Component
public class JpaAccountDeletionOperationRepository implements AccountDeletionOperationRepository {

    private final AccountDeletionOperationJpaRepository repository;
    private final ObjectMapper objectMapper;

    /** Creates the repository with the underlying Spring Data JPA repository and Jackson mapper. */
    public JpaAccountDeletionOperationRepository(
            AccountDeletionOperationJpaRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<AccountDeletionOperationResult> findByIdAndUserId(UUID id, UUID userId) {
        return repository.findByIdAndUserId(id, userId).map(this::toResult);
    }

    @Override
    public Optional<PersistedOperationReceipt> findByUserIdAndIdempotencyKey(
            UUID userId, String idempotencyKey) {
        return repository
                .findByUserIdAndIdempotencyKey(userId, idempotencyKey)
                .map(
                        entity ->
                                new PersistedOperationReceipt(
                                        entity.getId(),
                                        entity.getUserId(),
                                        entity.getAccountId(),
                                        entity.getIdempotencyKey(),
                                        entity.getRequestHash(),
                                        entity.getTransferPolicy(),
                                        toResult(entity)));
    }

    @Override
    public void save(
            UUID operationId,
            UUID userId,
            UUID accountId,
            String idempotencyKey,
            String requestHash,
            String previewRevision,
            String transferPolicy,
            UUID backupJobId,
            OffsetDateTime backupAcknowledgedAt,
            OffsetDateTime backupSkippedAt,
            AccountDeletionOperationResult result) {
        AccountDeletionOperationEntity entity = new AccountDeletionOperationEntity();
        entity.setId(operationId);
        entity.setUserId(userId);
        entity.setAccountId(accountId);
        entity.setIdempotencyKey(idempotencyKey);
        entity.setRequestHash(requestHash);
        entity.setPreviewRevision(previewRevision);
        entity.setTransferPolicy(transferPolicy);
        entity.setBackupJobId(backupJobId);
        entity.setBackupAcknowledgedAt(backupAcknowledgedAt);
        entity.setBackupSkippedAt(backupSkippedAt);
        try {
            entity.setCountsJson(objectMapper.writeValueAsString(result));
        } catch (JacksonException e) {
            throw new IllegalStateException("Failed to serialize deletion operation result to JSON", e);
        }
        entity.setCompletedAt(result.completedAt());
        repository.save(entity);
    }

    private AccountDeletionOperationResult toResult(AccountDeletionOperationEntity entity) {
        try {
            return objectMapper.readValue(entity.getCountsJson(), AccountDeletionOperationResult.class);
        } catch (JacksonException e) {
            throw new IllegalStateException(
                    "Failed to deserialize deletion operation result from JSON", e);
        }
    }
}
