package kakeibo.api.mapper;

import kakeibo.api.contract.transactions.TransactionTypeDto;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;

/** Converts temporary transaction API/read types at the HTTP delivery boundary. */
public final class TransactionTypeMapper {

  private TransactionTypeMapper() {}

  /** Converts an API/read type to the canonical write-side transaction type. */
  public static TransactionType toDomain(TransactionTypeDto type) {
    if (type == null) {
      throw new IllegalArgumentException("read transaction type is required");
    }
    return TransactionType.valueOf(type.name());
  }

  /** Converts a command-supported canonical type to the temporary API/read type. */
  public static TransactionTypeDto toRead(TransactionType type) {
    if (type == null) {
      throw new IllegalArgumentException("transaction type is required");
    }
    return TransactionTypeDto.valueOf(type.name());
  }
}
