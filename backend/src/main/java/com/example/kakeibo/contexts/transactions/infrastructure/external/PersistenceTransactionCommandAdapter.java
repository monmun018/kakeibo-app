package com.example.kakeibo.contexts.transactions.infrastructure.external;

import com.example.kakeibo.contexts.transactions.application.TransactionCommandPort;
import com.example.kakeibo.contexts.transactions.application.TransactionCommandResult;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionCommandEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionCommandRepository;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
public class PersistenceTransactionCommandAdapter implements TransactionCommandPort {

    private static final int COMMAND_KEY_MAX = 120;

    private final TransactionCommandRepository transactionCommandRepository;

    public PersistenceTransactionCommandAdapter(TransactionCommandRepository transactionCommandRepository) {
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
        return transactionCommandRepository.findByUserIdAndCommandKey(userId, commandKey)
                .map(this::toResult)
                .orElse(null);
    }

    @Override
    public TransactionCommandResult persist(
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
                command.getResultTransactionId(),
                command.getCommandKey(),
                command.getCreatedAt());
    }
}
