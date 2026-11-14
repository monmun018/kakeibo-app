package kakeibo.contexts.ledger.transaction.application;

import java.util.UUID;

/** Exposes Ledger transaction mutations in business-intent language. */
public interface TransactionCommands {

    /** Records one income or expense entry with command-key replay protection. */
    TransactionCommandResult recordEntry(RecordEntryCommand command);

    /** Records a transfer between two owned accounts with command-key replay protection. */
    TransactionCommandResult recordTransfer(RecordTransferCommand command);

    /** Replaces the editable facts of an active transaction. */
    TransactionCommandResult updateEntry(UpdateEntryCommand command);

    /** Soft-deletes an active transaction and publishes its deletion event. */
    void deleteEntry(DeleteEntryCommand command);

    /** Records a source-backed transaction with source idempotency when a key is supplied. */
    UUID recordImportedTransaction(RecordImportedTransactionCommand command);

    /**
     * Records a source-backed entry after deriving currency and direction from current locked Ledger
     * facts.
     */
    UUID recordCategorizedImportedTransaction(RecordCategorizedImportedTransactionCommand command);

    /**
     * Restores a flexible imported transaction's source-controlled fields back to its immutable
     * external statement state.
     */
    UUID resetImportedTransaction(ResetImportedTransactionCommand command);

    /**
     * Validates that a category belongs to the acting user before a caller persists preparatory state
     * for a future Ledger transaction.
     *
     * @throws kakeibo.sharedkernel.application.NotFoundException when the category is not owned by
     *     the acting user
     */
    void validateCategory(ValidateTransactionCategoryCommand command);
}
