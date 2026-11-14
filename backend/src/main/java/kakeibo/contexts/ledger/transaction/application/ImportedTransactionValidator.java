package kakeibo.contexts.ledger.transaction.application;

/** Validates an imported transaction review against Ledger ownership and domain invariants. */
public interface ImportedTransactionValidator {

    /** Resolves owned Ledger facts and rejects a review that cannot be recorded unchanged. */
    void validate(ValidateImportedTransactionCommand command);
}
