package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandLog;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandResult;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/** Implements durable command replay and accepted-command logging with JPA. */
@Component
public final class JpaTransactionCommandLog implements TransactionCommandLog {

    private static final int COMMAND_KEY_MAX = 120;

    private final TransactionCommandRepository transactionCommandRepository;

    /** Creates the command log over its dedicated Spring Data repository. */
    public JpaTransactionCommandLog(TransactionCommandRepository transactionCommandRepository) {
        this.transactionCommandRepository = transactionCommandRepository;
    }

    @Override
    public String normalizeCommandKey(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("commandKey is required");
        }
        String normalized = raw.trim();
        if (normalized.length() > COMMAND_KEY_MAX) {
            throw new IllegalArgumentException("commandKey max length is 120");
        }
        return normalized;
    }

    @Override
    public TransactionCommandResult existingResult(UUID userId, String commandKey) {
        return transactionCommandRepository
                .findByUserIdAndCommandKey(userId, commandKey)
                .map(this::toResult)
                .orElse(null);
    }

    @Override
    public TransactionCommandResult record(
            UUID userId,
            String commandType,
            String commandKey,
            UUID transactionId,
            OffsetDateTime acceptedAt) {
        TransactionCommandEntity command = new TransactionCommandEntity();
        command.setUserId(userId);
        command.setCommandType(commandType.toUpperCase(Locale.ROOT));
        command.setCommandKey(commandKey);
        command.setResultTransactionId(transactionId);
        command.setCreatedAt(acceptedAt);
        try {
            transactionCommandRepository.save(command);
        } catch (DataIntegrityViolationException ex) {
            TransactionCommandResult existing = existingResult(userId, commandKey);
            if (existing != null) {
                return existing;
            }
            throw ex;
        }
        return new TransactionCommandResult(transactionId, commandKey, acceptedAt);
    }

    private TransactionCommandResult toResult(TransactionCommandEntity command) {
        return new TransactionCommandResult(
                command.getResultTransactionId(), command.getCommandKey(), command.getCreatedAt());
    }
}
