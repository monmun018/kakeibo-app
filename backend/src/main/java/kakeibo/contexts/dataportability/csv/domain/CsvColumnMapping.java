package kakeibo.contexts.dataportability.csv.domain;

/** Maps standard Kakeibo transaction attributes to CSV column headers or indices. */
public record CsvColumnMapping(
        String txnDateColumn,
        String amountColumn,
        String incomeAmountColumn,
        String expenseAmountColumn,
        String typeColumn,
        String accountColumn,
        String toAccountColumn,
        String categoryColumn,
        String counterpartyColumn,
        String noteColumn) {

    /** Returns an empty mapping when columns are not yet recognized. */
    public static CsvColumnMapping empty() {
        return new CsvColumnMapping(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /** Validates whether minimum mandatory columns are mapped for execution. */
    public boolean isValid() {
        boolean hasDate = txnDateColumn != null && !txnDateColumn.isBlank();
        boolean hasAmount =
                (amountColumn != null && !amountColumn.isBlank())
                        || (incomeAmountColumn != null && !incomeAmountColumn.isBlank())
                        || (expenseAmountColumn != null && !expenseAmountColumn.isBlank());
        return hasDate && hasAmount;
    }
}
