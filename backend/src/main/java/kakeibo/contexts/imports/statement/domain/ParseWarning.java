package kakeibo.contexts.imports.statement.domain;

/** Describes a recoverable statement-row or metadata parsing problem. */
public record ParseWarning(Code code, String message, int rowIndex, String rawLine) {

    /** Stable warning categories emitted by statement profiles. */
    public enum Code {
        METADATA_PERIOD_NOT_FOUND,
        METADATA_CURRENCY_NOT_FOUND,
        ROW_AMOUNT_NOT_FOUND,
        ROW_AMOUNT_UNPARSEABLE,
        ROW_DATE_UNPARSEABLE,
        ROW_OUT_OF_PERIOD,
        ROW_MISSING_DESCRIPTION,
        ORPHAN_CONTINUATION_LINE,
        BALANCE_UNPARSEABLE,
        CURRENCY_IN_ROW_CONFLICT_WITH_HEADER,
        SUSPICIOUS_TOKENIZATION
    }
}
