package kakeibo.api.mapper;

import kakeibo.api.contract.transactions.TransactionTypeDto;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;

/** Converts temporary transaction API/read types at the HTTP delivery boundary. */
public final class TransactionTypeMapper {

    private TransactionTypeMapper() {}

    /**
     * Converts a non-null API/read type to the canonical write-side {@link TransactionType},
     * throwing {@link IllegalArgumentException} when {@code type} is {@code null}.
     */
    public static TransactionType toDomain(TransactionTypeDto type) {
        if (type == null) {
            throw new IllegalArgumentException("read transaction type is required");
        }
        return switch (type) {
            case INCOME -> TransactionType.INCOME;
            case EXPENSE -> TransactionType.EXPENSE;
            case TRANSFER -> TransactionType.TRANSFER;
        };
    }

    /**
     * Converts a non-null command-supported {@link TransactionType} to the temporary API/read DTO,
     * throwing {@link IllegalArgumentException} for {@code null}, {@code OPENING_BALANCE}, or
     * {@code ADJUSTMENT}.
     */
    public static TransactionTypeDto toRead(TransactionType type) {
        if (type == null) {
            throw new IllegalArgumentException("transaction type is required");
        }
        return switch (type) {
            case INCOME -> TransactionTypeDto.INCOME;
            case EXPENSE -> TransactionTypeDto.EXPENSE;
            case TRANSFER -> TransactionTypeDto.TRANSFER;
            case OPENING_BALANCE, ADJUSTMENT ->
                    throw new IllegalArgumentException("Transaction type has no direct read representation");
        };
    }
}
