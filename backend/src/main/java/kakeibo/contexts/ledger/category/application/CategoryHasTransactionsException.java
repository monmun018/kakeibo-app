package kakeibo.contexts.ledger.category.application;

/** Signals that a category cannot be deleted while active transactions still reference it. */
public final class CategoryHasTransactionsException extends RuntimeException {

    /** Creates the domain failure without exposing persistence details to callers. */
    public CategoryHasTransactionsException() {
        super("Category has existing transactions");
    }
}
